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
import android.view.accessibility.AccessibilityWindowInfo
import com.example.overlay.OverlayStateBridge
import com.example.overlay.OverlayVisualEffect
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class AaZarAccessibilityService : AccessibilityService() {

    private val isCancelled = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lastScanTimeMs = AtomicLong(0L)
    private var scheduledScanRunnable: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        isCancelled.set(false)
        AccessibilityBridge.attach(this)
        refreshAndPublishLiveSnapshot()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            AccessibilityBridge.updateCurrentPackage(pkg)
        }
        scheduleThrottledLiveScan()
    }

    override fun onInterrupt() {
        AccessibilityBridge.setExecuting(false, "Bedienungshilfe unterbrochen.")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        isCancelled.set(true)
        scheduledScanRunnable = null
        mainHandler.removeCallbacksAndMessages(null)
        AccessibilityBridge.detach()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isCancelled.set(true)
        scheduledScanRunnable = null
        mainHandler.removeCallbacksAndMessages(null)
        AccessibilityBridge.detach()
        super.onDestroy()
    }

    private fun scheduleThrottledLiveScan() {
        val now = System.currentTimeMillis()
        val elapsed = now - lastScanTimeMs.get()
        if (elapsed >= 350L) {
            lastScanTimeMs.set(now)
            refreshAndPublishLiveSnapshot()
            return
        }
        if (scheduledScanRunnable == null) {
            val runnable = Runnable {
                scheduledScanRunnable = null
                lastScanTimeMs.set(System.currentTimeMillis())
                refreshAndPublishLiveSnapshot()
            }
            scheduledScanRunnable = runnable
            mainHandler.postDelayed(runnable, (350L - elapsed).coerceAtLeast(80L))
        }
    }

    fun refreshAndPublishLiveSnapshot(): LiveScreenSnapshot? {
        val roots = collectApplicationRoots()
        if (roots.isEmpty()) return null

        val (screenW, screenH) = screenDimensions()
        val safeW = screenW.coerceAtLeast(1f)
        val safeH = screenH.coerceAtLeast(1f)

        val fullLines = LinkedHashSet<String>()
        val clickables = mutableListOf<LiveScreenElement>()
        val seenBounds = HashSet<String>()
        var nextId = 1

        for (root in roots) {
            traverseForSnapshot(
                node = root,
                screenW = safeW,
                screenH = safeH,
                fullLines = fullLines,
                clickables = clickables,
                seenBounds = seenBounds,
                nextIdProvider = { nextId++ }
            )
        }

        val activePkg = roots.firstOrNull()?.packageName?.toString()
            ?: AccessibilityBridge.currentPackage.value

        val snapshot = LiveScreenSnapshot(
            packageName = activePkg,
            fullTextLines = fullLines.take(160),
            clickableElements = clickables.take(60),
            updatedAtMs = System.currentTimeMillis()
        )
        AccessibilityBridge.updateLiveSnapshot(snapshot)
        return snapshot
    }

    private fun traverseForSnapshot(
        node: AccessibilityNodeInfo,
        screenW: Float,
        screenH: Float,
        fullLines: MutableSet<String>,
        clickables: MutableList<LiveScreenElement>,
        seenBounds: MutableSet<String>,
        nextIdProvider: () -> Int
    ) {
        if (fullLines.size >= 160 && clickables.size >= 60) return

        val visible = node.isVisibleToUser
        if (visible) {
            val rect = Rect()
            node.getBoundsInScreen(rect)

            val rawText = node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
            val rawDesc = node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }
            val rawHint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim()?.takeIf { it.isNotBlank() }
            } else null

            val primaryText = rawText ?: rawDesc ?: rawHint
            if (primaryText != null && fullLines.size < 160) {
                fullLines.add(primaryText)
            }
            if (rawDesc != null && rawText != null && rawDesc != rawText && fullLines.size < 160) {
                fullLines.add(rawDesc)
            }

            val editable = isNodeEditable(node)
            val interactive = node.isClickable || node.isLongClickable || editable ||
                node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }

            if (interactive && !rect.isEmpty && rect.width() >= 12 && rect.height() >= 12 && clickables.size < 60) {
                val descendantLabel = primaryText ?: findFirstDescendantLabel(node)
                    ?: if (editable) "Eingabefeld" else null
                if (!descendantLabel.isNullOrBlank()) {
                    val key = "${rect.left},${rect.top},${rect.right},${rect.bottom}"
                    if (seenBounds.add(key)) {
                        clickables.add(
                            LiveScreenElement(
                                id = nextIdProvider(),
                                label = descendantLabel.take(80),
                                isClickable = node.isClickable,
                                isEditable = editable,
                                isScrollable = node.isScrollable,
                                left = rect.left,
                                top = rect.top,
                                right = rect.right,
                                bottom = rect.bottom,
                                centerXRatio = (rect.centerX() / screenW).coerceIn(0.02f, 0.98f),
                                centerYRatio = (rect.centerY() / screenH).coerceIn(0.02f, 0.98f)
                            )
                        )
                    }
                }
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            traverseForSnapshot(
                node = child,
                screenW = screenW,
                screenH = screenH,
                fullLines = fullLines,
                clickables = clickables,
                seenBounds = seenBounds,
                nextIdProvider = nextIdProvider
            )
        }
    }

    private fun isNodeEditable(node: AccessibilityNodeInfo): Boolean {
        return node.isEditable ||
            node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT } ||
            node.className?.toString()?.contains("EditText", ignoreCase = true) == true
    }

    private fun findFirstDescendantLabel(node: AccessibilityNodeInfo, depth: Int = 0): String? {
        if (depth > 4) return null
        val direct = nodeLabel(node)
        if (!direct.isNullOrBlank()) return direct
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findFirstDescendantLabel(child, depth + 1)?.let { return it }
        }
        return null
    }

    fun cancelPendingActions() {
        isCancelled.set(true)
        mainHandler.removeCallbacksAndMessages(null)
        OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.ClearHighlight)
        OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.ClearProjection)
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
        val roots = collectApplicationRoots()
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
                    scheduleThrottledLiveScan()
                    return true
                }
            }
        }
        return performSwipeGesture(if (forward) "UP" else "DOWN")
    }

    fun performTapGestureRatio(xRatio: Float, yRatio: Float): Boolean {
        isCancelled.set(false)
        val (width, height) = screenDimensions()
        val x = width * xRatio.coerceIn(0.02f, 0.98f)
        val y = height * yRatio.coerceIn(0.02f, 0.98f)

        OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.MoveToPoint(x, y, "Tippe"))
        return dispatchTapAtPoint(x, y, "Tippen ausgeführt")
    }

    fun performLongPressRatio(xRatio: Float, yRatio: Float): Boolean {
        isCancelled.set(false)
        val (width, height) = screenDimensions()
        val x = width * xRatio.coerceIn(0.02f, 0.98f)
        val y = height * yRatio.coerceIn(0.02f, 0.98f)

        OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.MoveToPoint(x, y, "Lange drücken"))
        return dispatchLongPressAtPoint(x, y, "Langes Drücken ausgeführt")
    }

    fun moveDotDirectlyToTarget(target: String): Boolean {
        isCancelled.set(false)
        val cleaned = target.trim()
        if (cleaned.isBlank()) return false

        AccessibilityBridge.resolveScreenZoneRatio(cleaned)?.let { (xr, yr) ->
            OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.MoveToRatio(xr, yr, "Direkt am Ziel"))
            AccessibilityBridge.setExecuting(false, "Direkt zu „$cleaned“ bewegt")
            return true
        }

        if (cleaned.startsWith("#")) {
            val id = cleaned.removePrefix("#").toIntOrNull()
            val el = AccessibilityBridge.liveScreenSnapshot.value?.clickableElements?.firstOrNull { it.id == id }
            if (el != null) {
                val cx = ((el.left + el.right) / 2f)
                val cy = ((el.top + el.bottom) / 2f)
                OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.MoveToPoint(cx, cy, "Direkt am Ziel"))
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.HighlightRect(el.left, el.top, el.right, el.bottom, el.label)
                )
                AccessibilityBridge.setExecuting(false, "Direkt zu „${el.label}“ bewegt")
                return true
            }
        }

        val targetLower = cleaned.lowercase(Locale.GERMAN)
        val node = findBestMatchingNode(targetLower)
        if (node != null) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                val label = nodeLabel(node) ?: cleaned
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.MoveToPoint(rect.centerX().toFloat(), rect.centerY().toFloat(), "Direkt am Ziel")
                )
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.HighlightRect(rect.left, rect.top, rect.right, rect.bottom, label)
                )
                AccessibilityBridge.setExecuting(false, "Direkt zu „$label“ bewegt")
                return true
            }
        }

        val cached = AccessibilityBridge.liveScreenSnapshot.value?.clickableElements
            ?.firstOrNull { it.label.lowercase(Locale.GERMAN).contains(targetLower) }
        if (cached != null) {
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.MoveToRatio(cached.centerXRatio, cached.centerYRatio, "Direkt am Ziel")
            )
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.HighlightRect(cached.left, cached.top, cached.right, cached.bottom, cached.label)
            )
            AccessibilityBridge.setExecuting(false, "Direkt zu „${cached.label}“ bewegt")
            return true
        }

        return false
    }

    suspend fun insertTextIntoBox(textToInsert: String, targetBoxHint: String? = null): TextInsertResult {
        isCancelled.set(false)
        if (textToInsert.isEmpty()) {
            return TextInsertResult(false, "Kein Text zum Einfügen angegeben.")
        }

        var editableNodes = collectAllVisibleEditableNodes()

        // If no editable field is active yet, try opening a matching search/input bar (e.g. YouTube/Chrome/Play Store)
        if (editableNodes.isEmpty()) {
            val openerNode = findOpenerNodeForBox(targetBoxHint)
            if (openerNode != null) {
                val clicked = openerNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (!clicked) {
                    val r = Rect()
                    openerNode.getBoundsInScreen(r)
                    if (!r.isEmpty) {
                        dispatchTapAtPoint(r.centerX().toFloat(), r.centerY().toFloat(), "Eingabefeld öffnen")
                    }
                }
                delay(420L)
                if (isCancelled.get()) {
                    return TextInsertResult(false, "Vorgang abgebrochen.")
                }
                editableNodes = collectAllVisibleEditableNodes()
            }
        }

        if (editableNodes.isEmpty()) {
            return TextInsertResult(
                false,
                "Kein Eingabefeld/Textkasten auf dem aktuellen Bildschirm gefunden. Tippe zuerst ein Textfeld an oder öffne eine Suche."
            )
        }

        val chosen = pickBestEditableNode(editableNodes, targetBoxHint)
        if (chosen.isPassword) {
            return TextInsertResult(
                false,
                "Passwortfelder füllt aaZar aus Sicherheitsgründen nicht automatisch aus."
            )
        }

        val rect = Rect()
        chosen.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.MoveToPoint(rect.centerX().toFloat(), rect.centerY().toFloat(), "Füge Text ein")
            )
        }

        chosen.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        if (!chosen.isFocused) {
            chosen.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToInsert)
        }
        val setOk = chosen.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        return if (setOk) {
            if (!rect.isEmpty) {
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.HighlightRect(rect.left, rect.top, rect.right, rect.bottom, "Eingefügt: $textToInsert")
                )
            }
            mainHandler.postDelayed({ refreshAndPublishLiveSnapshot() }, 250L)
            AccessibilityBridge.setExecuting(false, "Text „$textToInsert“ eingefügt")
            TextInsertResult(true, "Text „$textToInsert“ in das Eingabefeld eingefügt.")
        } else {
            AccessibilityBridge.setExecuting(false, "Text einfügen fehlgeschlagen")
            TextInsertResult(false, "Dieses Eingabefeld hat das direkte Einfügen blockiert.")
        }
    }

    private fun collectAllVisibleEditableNodes(): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        for (root in collectApplicationRoots()) {
            collectEditableRecursive(root, result)
        }
        return result
    }

    private fun collectEditableRecursive(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        if (isNodeEditable(node) && isNodeVisible(node)) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectEditableRecursive(child, out)
        }
    }

    private fun pickBestEditableNode(
        candidates: List<AccessibilityNodeInfo>,
        targetBoxHint: String?
    ): AccessibilityNodeInfo {
        val hintTrimmed = targetBoxHint?.trim().orEmpty()
        if (hintTrimmed.startsWith("#")) {
            val id = hintTrimmed.removePrefix("#").toIntOrNull()
            val el = AccessibilityBridge.liveScreenSnapshot.value?.clickableElements?.firstOrNull { it.id == id }
            if (el != null) {
                val match = candidates.firstOrNull { node ->
                    val r = Rect()
                    node.getBoundsInScreen(r)
                    r.contains((el.left + el.right) / 2, (el.top + el.bottom) / 2) ||
                        Rect.intersects(r, Rect(el.left, el.top, el.right, el.bottom))
                }
                if (match != null) return match
            }
        }

        val hintLower = hintTrimmed.lowercase(Locale.GERMAN)
        val genericWords = setOf("", "kasten", "textkasten", "box", "feld", "textfeld", "eingabefeld", "hier")
        if (hintLower !in genericWords) {
            val scored = candidates.maxByOrNull { node ->
                val text = node.text?.toString()?.lowercase(Locale.GERMAN).orEmpty()
                val desc = node.contentDescription?.toString()?.lowercase(Locale.GERMAN).orEmpty()
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.lowercase(Locale.GERMAN).orEmpty()
                } else ""
                val viewId = node.viewIdResourceName?.substringAfterLast('/')?.lowercase(Locale.ROOT).orEmpty()
                val parentDesc = node.parent?.contentDescription?.toString()?.lowercase(Locale.GERMAN).orEmpty()
                var score = 0
                if (hint.contains(hintLower) || desc.contains(hintLower) || text.contains(hintLower)) score += 10
                if (viewId.contains(hintLower) || parentDesc.contains(hintLower)) score += 6
                if (node.isFocused || node.isAccessibilityFocused) score += 2
                score
            }
            if (scored != null) {
                val desc = scored.contentDescription?.toString()?.lowercase(Locale.GERMAN).orEmpty()
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    scored.hintText?.toString()?.lowercase(Locale.GERMAN).orEmpty()
                } else ""
                val text = scored.text?.toString()?.lowercase(Locale.GERMAN).orEmpty()
                if (desc.contains(hintLower) || hint.contains(hintLower) || text.contains(hintLower)) {
                    return scored
                }
            }
        }

        return candidates.firstOrNull { it.isFocused || it.isAccessibilityFocused } ?: candidates.first()
    }

    private fun findOpenerNodeForBox(targetBoxHint: String?): AccessibilityNodeInfo? {
        val hintLower = targetBoxHint?.trim()?.lowercase(Locale.GERMAN).orEmpty()
        if (hintLower.isNotBlank()) {
            findBestMatchingNode(hintLower)?.let { matched ->
                return findClickableAncestor(matched) ?: matched
            }
        }
        val searchTokens = listOf("suchen", "suche", "search", "eingeben", "nachricht")
        for (token in searchTokens) {
            findBestMatchingNode(token)?.let { matched ->
                return findClickableAncestor(matched) ?: matched
            }
        }
        return null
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
        val cleaned = query.trim()
        if (cleaned.isBlank()) return false

        // Support #index syntax from LiveScreenElement
        if (cleaned.startsWith("#")) {
            val id = cleaned.removePrefix("#").toIntOrNull()
            if (id != null && AccessibilityBridge.clickElementById(id)) {
                return true
            }
        }

        val targetLower = cleaned.lowercase(Locale.GERMAN)
        val node = findBestMatchingNode(targetLower) ?: run {
            val cached = AccessibilityBridge.liveScreenSnapshot.value?.clickableElements
                ?.firstOrNull { it.label.lowercase(Locale.GERMAN).contains(targetLower) }
            if (cached != null) {
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.HighlightRect(cached.left, cached.top, cached.right, cached.bottom, cached.label)
                )
                return performTapGestureRatio(cached.centerXRatio, cached.centerYRatio)
            }
            return false
        }

        val rect = Rect()
        node.getBoundsInScreen(rect)

        val matchedLabel = nodeLabel(node) ?: query
        if (!rect.isEmpty) {
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.HighlightRect(rect.left, rect.top, rect.right, rect.bottom, matchedLabel)
            )
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.MoveToPoint(rect.centerX().toFloat(), rect.centerY().toFloat(), "Klicke")
            )
        }

        val clickable = findClickableAncestor(node)
        val clickedByAction = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        if (clickedByAction) {
            AccessibilityBridge.setExecuting(false, "Button „$matchedLabel“ angetippt")
            mainHandler.postDelayed({ refreshAndPublishLiveSnapshot() }, 250L)
            return true
        }

        if (!rect.isEmpty) {
            val tapped = dispatchTapAtPoint(
                rect.centerX().toFloat(),
                rect.centerY().toFloat(),
                "Button „$matchedLabel“ per Finger-Geste angetippt"
            )
            if (tapped) return true
        }

        AccessibilityBridge.setExecuting(false, "Element „$query“ nicht antippbar")
        return false
    }

    fun longPressNodeMatchingText(query: String): Boolean {
        isCancelled.set(false)
        val cleaned = query.trim()
        if (cleaned.isBlank()) return false

        if (cleaned.startsWith("#")) {
            val id = cleaned.removePrefix("#").toIntOrNull()
            val el = AccessibilityBridge.liveScreenSnapshot.value?.clickableElements?.firstOrNull { it.id == id }
            if (el != null) {
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.HighlightRect(el.left, el.top, el.right, el.bottom, el.label)
                )
                return performLongPressRatio(el.centerXRatio, el.centerYRatio)
            }
        }

        val targetLower = cleaned.lowercase(Locale.GERMAN)
        val node = findBestMatchingNode(targetLower) ?: run {
            val cached = AccessibilityBridge.liveScreenSnapshot.value?.clickableElements
                ?.firstOrNull { it.label.lowercase(Locale.GERMAN).contains(targetLower) }
            if (cached != null) {
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.HighlightRect(cached.left, cached.top, cached.right, cached.bottom, cached.label)
                )
                return performLongPressRatio(cached.centerXRatio, cached.centerYRatio)
            }
            return false
        }

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val matchedLabel = nodeLabel(node) ?: query
        if (!rect.isEmpty) {
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.HighlightRect(rect.left, rect.top, rect.right, rect.bottom, matchedLabel)
            )
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.MoveToPoint(rect.centerX().toFloat(), rect.centerY().toFloat(), "Lange drücken")
            )
        }

        var longClickable: AccessibilityNodeInfo? = node
        var depth = 0
        while (longClickable != null && depth < 6) {
            if (longClickable.isLongClickable && longClickable.isEnabled) break
            longClickable = longClickable.parent
            depth++
        }
        val longClickedByAction = longClickable?.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) ?: false
        if (longClickedByAction) {
            AccessibilityBridge.setExecuting(false, "„$matchedLabel“ lange gedrückt")
            mainHandler.postDelayed({ refreshAndPublishLiveSnapshot() }, 300L)
            return true
        }

        if (!rect.isEmpty) {
            val tapped = dispatchLongPressAtPoint(
                rect.centerX().toFloat(),
                rect.centerY().toFloat(),
                "„$matchedLabel“ per Geste lange gedrückt"
            )
            if (tapped) return true
        }

        AccessibilityBridge.setExecuting(false, "Element „$query“ nicht lange drückbar")
        return false
    }

    fun highlightNodeMatchingText(query: String): HighlightedScreenMatch? {
        isCancelled.set(false)
        val cleaned = query.trim()
        if (cleaned.isBlank()) return null

        if (cleaned.startsWith("#")) {
            val id = cleaned.removePrefix("#").toIntOrNull()
            val el = AccessibilityBridge.liveScreenSnapshot.value?.clickableElements?.firstOrNull { it.id == id }
            if (el != null) {
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.HighlightRect(el.left, el.top, el.right, el.bottom, el.label)
                )
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.MoveToPoint(el.right.toFloat(), ((el.top + el.bottom) / 2f), "Markiert")
                )
                return HighlightedScreenMatch(el.label, el.left, el.top, el.right, el.bottom)
            }
        }

        val targetLower = cleaned.lowercase(Locale.GERMAN)
        val boxKeywords = setOf("suchfeld", "eingabefeld", "textfeld", "kasten", "textkasten", "box")
        val node = if (targetLower in boxKeywords) {
            collectAllVisibleEditableNodes().firstOrNull() ?: findBestMatchingNode(targetLower)
        } else {
            findBestMatchingNode(targetLower)
                ?: cleaned.split(' ')
                    .filter { it.length >= 3 }
                    .firstNotNullOfOrNull { token -> findBestMatchingNode(token.lowercase(Locale.GERMAN)) }
        }

        if (node != null) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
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
                    OverlayVisualEffect.MoveToPoint(rect.right.toFloat(), rect.centerY().toFloat(), "Markiert")
                )
                AccessibilityBridge.setExecuting(false, "„$displayLabel“ auf dem Bildschirm markiert")

                return HighlightedScreenMatch(
                    matchedText = displayLabel,
                    left = rect.left,
                    top = rect.top,
                    right = rect.right,
                    bottom = rect.bottom
                )
            }
        }

        val cached = AccessibilityBridge.liveScreenSnapshot.value?.clickableElements
            ?.firstOrNull { it.label.lowercase(Locale.GERMAN).contains(targetLower) }
            ?: return null

        OverlayStateBridge.emitVisualEffect(
            OverlayVisualEffect.HighlightRect(cached.left, cached.top, cached.right, cached.bottom, cached.label)
        )
        OverlayStateBridge.emitVisualEffect(
            OverlayVisualEffect.MoveToPoint(cached.right.toFloat(), ((cached.top + cached.bottom) / 2f), "Markiert")
        )
        AccessibilityBridge.setExecuting(false, "„${cached.label}“ auf dem Bildschirm markiert")
        return HighlightedScreenMatch(cached.label, cached.left, cached.top, cached.right, cached.bottom)
    }

    fun collectVisibleUiSummary(): String? {
        return refreshAndPublishLiveSnapshot()?.toAiPromptSummary()
    }

    private fun dispatchTapAtPoint(x: Float, y: Float, doneLabel: String): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        AccessibilityBridge.setExecuting(true, "Drücke auf (${x.toInt()}, ${y.toInt()})")
        return dispatchSafeGesture(gesture, doneLabel)
    }

    private fun dispatchLongPressAtPoint(x: Float, y: Float, doneLabel: String): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 650L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        AccessibilityBridge.setExecuting(true, "Drücke lange auf (${x.toInt()}, ${y.toInt()})")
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
                    mainHandler.postDelayed({ refreshAndPublishLiveSnapshot() }, 250L)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    AccessibilityBridge.setExecuting(false, "Geste abgebrochen")
                }
            },
            mainHandler
        )
    }

    private fun collectApplicationRoots(): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { root ->
            list.add(root)
        }
        runCatching { windows }.getOrNull()?.forEach { win ->
            if (win.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) return@forEach
            val winRoot = win.root ?: return@forEach
            val isOverlayWin = win.type == AccessibilityWindowInfo.TYPE_SYSTEM &&
                winRoot.packageName?.toString() == packageName
            if (!isOverlayWin && winRoot !in list) {
                list.add(winRoot)
            }
        }
        return list
    }

    private fun findBestMatchingNode(queryLower: String): AccessibilityNodeInfo? {
        val roots = collectApplicationRoots()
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
        val viewId = node.viewIdResourceName?.substringAfterLast('/')?.lowercase(Locale.ROOT).orEmpty()
        if ((text.contains(queryLower) || desc.contains(queryLower) || hint.contains(queryLower) || viewId == queryLower) &&
            isNodeVisible(node)
        ) {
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
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim()?.takeIf { it.isNotBlank() }
            } else null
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
