package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class AaZarAccessibilityService : AccessibilityService() {

    private val isCancelled = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        isCancelled.set(false)
        AccessibilityBridge.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            AccessibilityBridge.updateCurrentPackage(pkg)
        }
    }

    override fun onInterrupt() {
        AccessibilityBridge.setExecuting(false, "Bedienungshilfe unterbrochen.")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        AccessibilityBridge.detach()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AccessibilityBridge.detach()
        super.onDestroy()
    }

    fun cancelPendingActions() {
        isCancelled.set(true)
        mainHandler.removeCallbacksAndMessages(null)
        AccessibilityBridge.setExecuting(false, "Aktionen abgebrochen.")
    }

    fun performBackAction(): Boolean {
        isCancelled.set(false)
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        AccessibilityBridge.setExecuting(false, if (ok) "Zurück ausgeführt" else "Zurück fehlgeschlagen")
        return ok
    }

    fun performHomeAction(): Boolean {
        isCancelled.set(false)
        val ok = performGlobalAction(GLOBAL_ACTION_HOME)
        AccessibilityBridge.setExecuting(false, if (ok) "Startbildschirm geöffnet" else "Startbildschirm fehlgeschlagen")
        return ok
    }

    fun performRecentsAction(): Boolean {
        isCancelled.set(false)
        val ok = performGlobalAction(GLOBAL_ACTION_RECENTS)
        AccessibilityBridge.setExecuting(false, if (ok) "Letzte Apps geöffnet" else "Letzte Apps fehlgeschlagen")
        return ok
    }

    fun performScrollAction(forward: Boolean): Boolean {
        isCancelled.set(false)
        val root = rootInActiveWindow
        if (root != null) {
            val scrollable = findScrollableNode(root)
            if (scrollable != null) {
                val action = if (forward) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                val result = scrollable.performAction(action)
                if (result) {
                    AccessibilityBridge.setExecuting(false, if (forward) "Nach unten gescrollt" else "Nach oben gescrollt")
                    return true
                }
            }
        }
        // Fallback to official GestureDescription scroll
        return performSwipeGesture(if (forward) "UP" else "DOWN")
    }

    fun performTapGestureRatio(xRatio: Float, yRatio: Float): Boolean {
        isCancelled.set(false)
        val (width, height) = screenDimensions()
        val x = (width * xRatio.coerceIn(0.05f, 0.95f))
        val y = (height * yRatio.coerceIn(0.05f, 0.95f))

        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        AccessibilityBridge.setExecuting(true, "Tippe auf Position (${x.toInt()}, ${y.toInt()})")
        return dispatchSafeGesture(gesture, "Tippen ausgeführt")
    }

    fun performSwipeGesture(direction: String): Boolean {
        isCancelled.set(false)
        val (width, height) = screenDimensions()
        val cx = width * 0.5f
        val cy = height * 0.5f

        val (startX, startY, endX, endY) = when (direction.uppercase(Locale.ROOT)) {
            "LEFT" -> listOf(width * 0.82f, cy, width * 0.18f, cy)
            "RIGHT" -> listOf(width * 0.18f, cy, width * 0.82f, cy)
            "DOWN" -> listOf(cx, height * 0.28f, cx, height * 0.74f)
            else -> listOf(cx, height * 0.74f, cx, height * 0.28f)
        }

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        AccessibilityBridge.setExecuting(true, "Wischen ($direction) wird ausgeführt")
        return dispatchSafeGesture(gesture, "Wischgeste abgeschlossen")
    }

    fun clickNodeMatchingText(query: String): Boolean {
        isCancelled.set(false)
        val root = rootInActiveWindow ?: return false
        val targetLower = query.trim().lowercase(Locale.GERMAN)
        if (targetLower.isBlank()) return false

        val node = findNodeByTextOrDesc(root, targetLower) ?: return false
        val clickable = findClickableAncestor(node)
        val clicked = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        AccessibilityBridge.setExecuting(
            false,
            if (clicked) "Element „$query“ angetippt" else "Element „$query“ nicht antippbar"
        )
        return clicked
    }

    /**
     * Collects visible UI labels ONLY when explicitly requested by the user.
     */
    fun collectVisibleUiSummary(): String? {
        val root = rootInActiveWindow ?: return null
        val labels = LinkedHashSet<String>()
        collectLabels(root, labels, maxCount = 24)
        return if (labels.isEmpty()) null else labels.joinToString("\n")
    }

    private fun dispatchSafeGesture(gesture: GestureDescription, doneLabel: String): Boolean {
        if (isCancelled.get()) {
            AccessibilityBridge.setExecuting(false, "Geste abgebrochen")
            return false
        }
        return dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    AccessibilityBridge.setExecuting(false, doneLabel)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    AccessibilityBridge.setExecuting(false, "Geste abgebrochen")
                }
            },
            mainHandler
        )
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findScrollableNode(child)
            if (found != null) return found
        }
        return null
    }

    private fun findNodeByTextOrDesc(node: AccessibilityNodeInfo, queryLower: String): AccessibilityNodeInfo? {
        val text = node.text?.toString()?.lowercase(Locale.GERMAN).orEmpty()
        val desc = node.contentDescription?.toString()?.lowercase(Locale.GERMAN).orEmpty()
        if (text.contains(queryLower) || desc.contains(queryLower)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByTextOrDesc(child, queryLower)
            if (found != null) return found
        }
        return null
    }

    private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.isEnabled) return current
            current = current.parent
            depth++
        }
        return null
    }

    private fun collectLabels(
        node: AccessibilityNodeInfo,
        out: MutableSet<String>,
        maxCount: Int
    ) {
        if (out.size >= maxCount) return
        val label = node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }
        if (label != null && label.length <= 60) {
            out.add(label)
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxCount) break
            val child = node.getChild(i) ?: continue
            collectLabels(child, out, maxCount)
        }
    }

    private fun screenDimensions(): Pair<Float, Float> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().toFloat() to bounds.height().toFloat()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels.toFloat() to metrics.heightPixels.toFloat()
        }
    }
}
