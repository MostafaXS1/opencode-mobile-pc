@file:Suppress("ktlint:standard:function-naming") // JNA binds libX11 by exact C symbol names

package io.github.beppe2880.opencodemobile.desktop

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference
import java.awt.Window

/**
 * Lets the window manager own window movement when the app draws its own title bar
 * (custom decorations), the way VSCode's custom title bar does: dragging the bar sends
 * `_NET_WM_MOVERESIZE` to the WM, so KWin/Mutter perform the move (with their snap
 * previews and animations) and maximizing goes through `_NET_WM_STATE`.
 *
 * Everything fails soft: no X11, no WM (headless Xvfb), or no matching window makes
 * every call return false and the caller keeps the manual drag implementation.
 * Requires libX11 (present on every Linux desktop; under Wayland the connection goes
 * through XWayland, whose WM is the compositor).
 */
object NativeWindowControl {

    private interface X11Lib : Library {
        fun XInitThreads(): Int

        fun XOpenDisplay(displayName: String?): Pointer?

        fun XCloseDisplay(display: Pointer): Int

        fun XDefaultRootWindow(display: Pointer): Long

        // Booleans are Int here: JNA marshals Java boolean as a -1 byte, which X rejects.
        fun XInternAtom(display: Pointer, atomName: String, onlyIfExists: Int): Long

        fun XSendEvent(display: Pointer, window: Long, propagate: Int, mask: Long, event: Pointer): Int

        fun XUngrabPointer(display: Pointer, time: Long): Int

        fun XFlush(display: Pointer): Int

        fun XSync(display: Pointer, discard: Int): Int

        fun XFree(data: Pointer): Int

        fun XGetWindowProperty(
            display: Pointer,
            window: Long,
            property: Long,
            longOffset: Long,
            longLength: Long,
            delete: Int,
            reqType: Long,
            actualTypeReturn: NativeLongByReference?,
            actualFormatReturn: IntByReference?,
            nItemsReturn: NativeLongByReference?,
            bytesAfterReturn: NativeLongByReference?,
            propReturn: PointerByReference?,
        ): Int

        fun XQueryTree(
            display: Pointer,
            window: Long,
            rootReturn: PointerByReference,
            parentReturn: PointerByReference,
            childrenReturn: PointerByReference,
            nChildrenReturn: IntByReference,
        ): Int
    }

    private const val CLIENT_MESSAGE = 33
    private const val SUBSTRUCTURE_REDIRECT_MASK = 1L shl 19
    private const val SUBSTRUCTURE_NOTIFY_MASK = 1L shl 20
    private const val XA_CARDINAL = 6L
    private const val XA_WINDOW = 33L
    private const val ANY_PROPERTY = 0L

    /** EWMH _NET_WM_MOVERESIZE direction for a whole-window move. */
    private const val MOVERESIZE_MOVE = 8L

    private const val WINDOW_TITLE = "OpenCode"

    private val lock = Any()
    private val x11: X11Lib? by lazy {
        runCatching { Native.load("X11", X11Lib::class.java) }.getOrNull()
    }

    private var display: Pointer? = null
    private var root: Long = 0
    private var wmChecked = false
    private var wmPresent = false
    private var windowId: Long = 0

    /** Opens the display and resolves WM/window state once, off the first drag. */
    fun prewarm() {
        synchronized(lock) {
            ensureDisplay()
            hasWindowManagerLocked()
            findWindowIdLocked()
        }
    }

    /** Whether an EWMH window manager owns this X display (false on bare Xvfb). */
    fun hasWindowManager(window: Window? = null): Boolean = synchronized(lock) {
        ensureDisplay() && hasWindowManagerLocked()
    }

    /**
     * Hands the current drag to the WM: it moves the window from the pointer position,
     * with its own edge snapping (and preview) and animations. Returns false when no WM
     * took the move, so the caller can fall back to manual dragging.
     */
    fun beginMove(window: Window, rootX: Int, rootY: Int): Boolean = synchronized(lock) {
        if (!ensureDisplay() || !hasWindowManagerLocked()) return@synchronized false
        val xid = findWindowIdLocked() ?: return@synchronized false
        val atom = intern("_NET_WM_MOVERESIZE", onlyIfExists = true) ?: return@synchronized false
        val lib = x11 ?: return@synchronized false
        // SDL/Chromium recipe for frameless dragging: AWT grabbed the pointer on press,
        // and the WM cannot take its own grab for the move until that grab is released.
        // Ungrab on AWT's own display connection (the grab owner), then send. Source 0
        // ("unknown") is what SDL sends; 1/2 were ignored by KWin in practice.
        val sendDisplay = awtDisplay() ?: display ?: return@synchronized false
        if (awtDisplay() != null) {
            runCatching {
                lib.XUngrabPointer(sendDisplay, 0)
                lib.XFlush(sendDisplay)
            }
        }
        // EWMH: root_x, root_y, direction, button, source.
        val sent = sendClientMessage(
            sendDisplay,
            xid,
            atom,
            longArrayOf(rootX.toLong(), rootY.toLong(), MOVERESIZE_MOVE, 1, 0),
        )
        runCatching { lib.XSync(sendDisplay, 0) }
        sent
    }

    /** Toggles maximization through the WM (animated), false to use Compose's placement. */
    fun toggleMaximized(window: Window): Boolean = synchronized(lock) {
        if (!ensureDisplay() || !hasWindowManagerLocked()) return@synchronized false
        val xid = findWindowIdLocked() ?: return@synchronized false
        val stateAtom = intern("_NET_WM_STATE", onlyIfExists = true) ?: return@synchronized false
        val vert = intern("_NET_WM_STATE_MAXIMIZED_VERT", onlyIfExists = true) ?: return@synchronized false
        val horz = intern("_NET_WM_STATE_MAXIMIZED_HORZ", onlyIfExists = true) ?: return@synchronized false
        // EWMH: action (2 = toggle), first property, second property, source, 0.
        val d = display ?: return@synchronized false
        sendClientMessage(d, xid, stateAtom, longArrayOf(2, vert, horz, 1, 0))
    }

    // -- internals (all under lock) -------------------------------------------

    private fun ensureDisplay(): Boolean {
        val lib = x11 ?: return false
        if (display != null) return true
        val opened = runCatching {
            lib.XInitThreads()
            lib.XOpenDisplay(null)
        }.getOrNull() ?: return false
        display = opened
        root = runCatching { lib.XDefaultRootWindow(opened) }.getOrDefault(0)
        return root != 0L
    }

    private fun intern(name: String, onlyIfExists: Boolean): Long? {
        val lib = x11 ?: return null
        val d = display ?: return null
        val atom = runCatching { lib.XInternAtom(d, name, if (onlyIfExists) 1 else 0) }.getOrDefault(0)
        return atom.takeIf { it != 0L }
    }

    private fun hasWindowManagerLocked(): Boolean {
        if (wmChecked) return wmPresent
        wmChecked = true
        val atom = intern("_NET_SUPPORTING_WM_CHECK", onlyIfExists = true) ?: return false
        wmPresent = longProperty(root, atom, XA_WINDOW) != null
        return wmPresent
    }

    private fun findWindowIdLocked(): Long? {
        if (windowId != 0L) return windowId
        val lib = x11 ?: return null
        val d = display ?: return null
        val pidAtom = intern("_NET_WM_PID", onlyIfExists = true) ?: return null
        val nameAtom = intern("_NET_WM_NAME", onlyIfExists = true)
        val myPid = ProcessHandle.current().pid()
        var firstPidMatch = 0L
        val rootRef = PointerByReference()
        val parentRef = PointerByReference()
        val childrenRef = PointerByReference()
        val countRef = IntByReference()
        val status = runCatching { lib.XQueryTree(d, root, rootRef, parentRef, childrenRef, countRef) }.getOrDefault(0)
        if (status == 0) return null
        val children = childrenRef.value ?: return null
        val count = countRef.value
        try {
            val ids = LongArray(count) { children.getLong(it * 8L) }
            for (xid in ids) {
                if (xid == 0L) continue
                if (longProperty(xid, pidAtom, XA_CARDINAL) != myPid) continue
                if (firstPidMatch == 0L) firstPidMatch = xid
                val name = nameAtom?.let { stringProperty(xid, it) }
                if (name == WINDOW_TITLE) {
                    windowId = xid
                    return xid
                }
            }
        } finally {
            runCatching { lib.XFree(children) }
        }
        if (firstPidMatch != 0L) windowId = firstPidMatch
        return firstPidMatch.takeIf { it != 0L }
    }

    /**
     * AWT's own X display connection, via sun.awt.X11.XToolkit.getDisplay() (opened
     * with --add-opens in the packaging). The pointer grab AWT took on press is owned
     * by this connection, so only it can release the grab for the WM move.
     */
    private val awtDisplay: Pointer? by lazy {
        runCatching {
            val toolkit = Class.forName("sun.awt.X11.XToolkit")
            val ptr = toolkit.getMethod("getDisplay").invoke(null) as? Long ?: return@runCatching null
            if (ptr != 0L) Pointer.createConstant(ptr) else null
        }.getOrNull()
    }

    private fun awtDisplay(): Pointer? = awtDisplay

    private fun sendClientMessage(display: Pointer, xid: Long, atom: Long, data: LongArray): Boolean {
        val lib = x11 ?: return false
        val d = display
        // XClientMessageEvent on LP64: type@0, serial@8, send_event@16, display@24,
        // window@32, message_type@40, format@48, data (5 longs) @56.
        val event = Memory(192)
        event.clear(192)
        event.setInt(0, CLIENT_MESSAGE)
        event.setLong(32, xid)
        event.setLong(40, atom)
        event.setInt(48, 32)
        data.forEachIndexed { index, value -> event.setLong(56L + index * 8, value) }
        val sent = runCatching {
            lib.XSendEvent(d, root, 0, SUBSTRUCTURE_REDIRECT_MASK or SUBSTRUCTURE_NOTIFY_MASK, event)
        }.getOrDefault(0)
        // XSendEvent only queues into the output buffer; without flush+sync the WM
        // never sees the message (this is why drags worked — beginMove synced — but
        // the maximize toggle, which did not, appeared dead).
        runCatching {
            lib.XFlush(d)
            lib.XSync(d, 0)
        }
        return sent != 0
    }

    private fun longProperty(window: Long, atom: Long, reqType: Long): Long? {
        val bytes = propertyBytes(window, atom, reqType, one = true) ?: return null
        if (bytes.size < 8) return null
        var value = 0L
        for (i in 0..7) value = value or ((bytes[i].toLong() and 0xFF) shl (8 * i))
        return value
    }

    private fun stringProperty(window: Long, atom: Long): String? {
        val utf8 = intern("UTF8_STRING", onlyIfExists = false)
        val bytes = propertyBytes(window, atom, utf8 ?: ANY_PROPERTY, one = false) ?: return null
        return runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()
    }

    /** Copies a property's bytes, or null when absent/unreadable. */
    private fun propertyBytes(window: Long, atom: Long, reqType: Long, one: Boolean): ByteArray? {
        val lib = x11 ?: return null
        val d = display ?: return null
        val typeRef = NativeLongByReference()
        val formatRef = IntByReference()
        val itemsRef = NativeLongByReference()
        val afterRef = NativeLongByReference()
        val dataRef = PointerByReference()
        val status = runCatching {
            lib.XGetWindowProperty(
                d, window, atom, 0, if (one) 1 else 1024, 0, reqType,
                typeRef, formatRef, itemsRef, afterRef, dataRef,
            )
        }.getOrDefault(-1)
        if (status != 0) return null
        val data = dataRef.value ?: return null
        val format = formatRef.value
        val items = itemsRef.value.toLong()
        val unit = when (format) {
            8 -> 1L
            16 -> 2L
            32 -> 8L
            else -> return runCatching { lib.XFree(data) }.let { null }
        }
        val length = (items * unit).coerceIn(0, 65536).toInt()
        val bytes = data.getByteArray(0, length)
        runCatching { lib.XFree(data) }
        return bytes
    }
}
