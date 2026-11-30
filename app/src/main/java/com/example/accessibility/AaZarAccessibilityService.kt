package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.overlay.OverlayStateBridge
import com.example.overlay.OverlayVisualEffect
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
        OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.ClearHighlight)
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

    fun performScrollAction(forward: Boolean, steps: Int = 1): Boolean {
        isCancelled.set(false)
        val safeSteps = steps.coerceIn(1, 5)
        val firstOk = performSingleScroll(forward)
        if (!firstOk) return false

        for (stepIndex in 1 until safeSteps) {
            mainHandler.postDelayed({
                if (!isCancelled.get()) {
                    performSingleScroll(forward)
                }
            }, stepIndex * 420L)
        }
        return true
    }

    private fun performSingleScroll(forward: Boolean): Boolean {
        val roots = collectActiveRoots()
        for (root in roots) {
            val scrollable = findScrollableNode(root)
            if (scrollable != null) {
                val action = if (forward) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                if (scrollable.performAction(action)) {
                    AccessibilityBridge.setExecuting(
                        false,
                        if (forward) "Nach unten gescrollt" else "Nach oben gescrollt"
                    )
                    return true
                }
            }
        }
        return performSwipeGesture(if (forward) "UP" else "DOWN")
    }

    fun performTapGestureRatio(xRatio: Float, yRatio: Float): Boolean {
        isCancelled.set(false)
        val (width, height) = screenDimensions()
        val x = width * xRatio.coerceIn(0.05f, 0.95f)
        val y = height * yRatio.coerceIn(0.05f, 0.95f)

        OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.HopToPoint(x, y, "Tippe"))
        return dispatchTapAtPoint(x, y, "Tippen ausgeführt")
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
        val targetLower = query.trim().lowercase(Locale.GERMAN)
        if (targetLower.isBlank()) return false

        val node = findBestMatchingNode(targetLower) ?: return false
        val rect = Rect()
        node.getBoundsInScreen(rect)

        val matchedLabel = nodeLabel(node) ?: query
        if (!rect.isEmpty) {
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.HighlightRect(rect.left, rect.top, rect.right, rect.bottom, matchedLabel)
            )
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.HopToPoint(rect.centerX().toFloat(), rect.centerY().toFloat(), "Klicke")
            )
        }

        val clickable = findClickableAncestor(node)
        val clickedByAction = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        if (clickedByAction) {
            AccessibilityBridge.setExecuting(false, "Element „$matchedLabel“ angetippt")
            return true
        }

        // Fallback: dispatch a physical tap gesture at the node's screen center
        if (!rect.isEmpty) {
            val tapped = dispatchTapAtPoint(
                rect.centerX().toFloat(),
                rect.centerY().toFloat(),
                "Element „$matchedLabel“ per Geste angetippt"
            )
            if (tapped) return true
        }

        AccessibilityBridge.setExecuting(false, "Element „$query“ nicht antippbar")
        return false
    }

    fun highlightNodeMatchingText(query: String): HighlightedScreenMatch? {
        isCancelled.set(false)
        val cleaned = query.trim()
        if (cleaned.isBlank()) return null
        val targetLower = cleaned.lowercase(Locale.GERMAN)

        val node = findBestMatchingNode(targetLower)
            ?: cleaned.split(' ')
                .filter { it.length >= 3 }
                .firstNotNullOfOrNull { token -> findBestMatchingNode(token.lowercase(Locale.GERMAN)) }
            ?: return null

        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty) return null

        node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
        val rawText = node.text?.toString().orEmpty()
        if (rawText.isNotEmpty()) {
            val args = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, rawText.length)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
        }

        val displayLabel = nodeLabel(node) ?: cleaned
        OverlayStateBridge.emitVisualEffect(
            OverlayVisualEffect.HighlightRect(rect.left, rect.top, rect.right, rect.bottom, displayLabel)
        )
        OverlayStateBridge.emitVisualEffect(
            OverlayVisualEffect.HopToPoint(rect.right.toFloat(), rect.centerY().toFloat(), "Markiert")
        )
        AccessibilityBridge.setExecuting(false, "Text „$displayLabel“ auf dem Bildschirm markiert")

        return HighlightedScreenMatch(
            matchedText = displayLabel,
            left = rect.left,
            top = rect.top,
            right = rect.right,
            bottom = rect.bottom
        )
    }

    /**
     * Collects visible UI labels ONLY when explicitly requested by the user.
     */
    fun collectVisibleUiSummary(): String? {
        val roots = collectActiveRoots()
        if (roots.isEmpty()) return null
        val labels = LinkedHashSet<String>()
        for (root in roots) {
            if (labels.size >= 35) break
            collectLabels(root, labels, maxCount = 35)
        }
        return if (labels.isEmpty()) null else labels.joinToString("\n")
    }

    private fun dispatchTapAtPoint(x: Float, y: Float, doneLabel: String): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        AccessibilityBridge.setExecuting(true, "Tippe auf (${x.toInt()}, ${y.toInt()})")
        return dispatchSafeGesture(gesture, doneLabel)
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

    private fun collectActiveRoots(): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        val selfPkg = packageName
        rootInActiveWindow?.let { root ->
            list.add(root)
        }
        runCatching { windows }.getOrNull()?.forEach { win ->
            val winRoot = win.root ?: return@forEach
            val winPkg = winRoot.packageName?.toString()
            if (winPkg != selfPkg && winRoot !in list) {
                list.add(winRoot)
            }
        }
        return list
    }

    private fun findBestMatchingNode(queryLower: String): AccessibilityNodeInfo? {
        val roots = collectActiveRoots()
        for (root in roots) {
            findNodeExact(root, queryLower)?.let { return it }
        }
        for (root in roots) {
            findNodePartial(root, queryLower)?.let { return it }
        }
        return null
    }

    private fun findNodeExact(node: AccessibilityNodeInfo, queryLower: String): AccessibilityNodeInfo? {
        val text = node.text?.toString()?.trim()?.lowercase(Locale.GERMAN).orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.GERMAN).orEmpty()
        if ((text == queryLower || desc == queryLower) && isNodeVisible(node)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNodeExact(child, queryLower)?.let { return it }
        }
        return null
    }

    private fun findNodePartial(node: AccessibilityNodeInfo, queryLower: String): AccessibilityNodeInfo? {
        val text = node.text?.toString()?.lowercase(Locale.GERMAN).orEmpty()
        val desc = node.contentDescription?.toString()?.lowercase(Locale.GERMAN).orEmpty()
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()?.lowercase(Locale.GERMAN).orEmpty()
        } else ""
        if ((text.contains(queryLower) || desc.contains(queryLower) || hint.contains(queryLower)) && isNodeVisible(node)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNodePartial(child, queryLower)?.let { return it }
        }
        return null
    }

    private fun isNodeVisible(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        return !rect.isEmpty && node.isVisibleToUser
    }

    private fun nodeLabel(node: AccessibilityNodeInfo): String? {
        return node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }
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
        val label = nodeLabel(node)
        if (label != null && label.length <= 70) {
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
