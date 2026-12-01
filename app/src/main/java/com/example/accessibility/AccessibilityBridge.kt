package com.example.accessibility

import com.example.overlay.OverlayStateBridge
import com.example.overlay.OverlayVisualEffect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.Locale

data class HighlightedScreenMatch(
    val matchedText: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

data class TextInsertResult(
    val success: Boolean,
    val message: String
)

data class LiveScreenElement(
    val id: Int,
    val label: String,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val centerXRatio: Float,
    val centerYRatio: Float
)

data class LiveScreenSnapshot(
    val packageName: String? = null,
    val fullTextLines: List<String> = emptyList(),
    val clickableElements: List<LiveScreenElement> = emptyList(),
    val updatedAtMs: Long = 0L
) {
    val fullTextCombined: String
        get() = fullTextLines.joinToString("\n")

    fun toAiPromptSummary(maxTextChars: Int = 2800): String {
        return buildString {
            if (!packageName.isNullOrBlank()) {
                append("Aktuelle App: $packageName\n")
            }
            if (clickableElements.isNotEmpty()) {
                append("Sichtbare Buttons & Eingabefelder:\n")
                clickableElements.take(32).forEach { el ->
                    val xPct = (el.centerXRatio * 100).toInt()
                    val yPct = (el.centerYRatio * 100).toInt()
                    val kindTag = if (el.isEditable) " [Eingabefeld/Kasten]" else ""
                    append("• [#${el.id}]$kindTag \"${el.label}\" (x=$xPct%, y=$yPct%)\n")
                }
            }
            if (fullTextLines.isNotEmpty()) {
                append("Sichtbarer Bildschirmtext:\n")
                var totalLen = 0
                for (line in fullTextLines) {
                    if (totalLen + line.length > maxTextChars) break
                    append(line).append('\n')
                    totalLen += line.length + 1
                }
            }
        }.trim()
    }
}

object AccessibilityBridge {

    private var serviceRef: WeakReference<AaZarAccessibilityService>? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _currentPackage = MutableStateFlow<String?>(null)
    val currentPackage: StateFlow<String?> = _currentPackage.asStateFlow()

    private val _lastActionFeedback = MutableStateFlow<String?>(null)
    val lastActionFeedback: StateFlow<String?> = _lastActionFeedback.asStateFlow()

    private val _isExecutingAction = MutableStateFlow(false)
    val isExecutingAction: StateFlow<Boolean> = _isExecutingAction.asStateFlow()

    private val _liveScreenSnapshot = MutableStateFlow<LiveScreenSnapshot?>(null)
    val liveScreenSnapshot: StateFlow<LiveScreenSnapshot?> = _liveScreenSnapshot.asStateFlow()

    fun attach(service: AaZarAccessibilityService) {
        serviceRef = WeakReference(service)
        _isConnected.value = true
        _lastActionFeedback.value = "Bedienungshilfe & Live-Bildschirm verbunden"
    }

    fun detach() {
        serviceRef = null
        _isConnected.value = false
        _isExecutingAction.value = false
    }

    fun updateCurrentPackage(packageName: String?) {
        _currentPackage.value = packageName
    }

    fun updateLiveSnapshot(snapshot: LiveScreenSnapshot) {
        _liveScreenSnapshot.value = snapshot
    }

    fun setExecuting(executing: Boolean, feedback: String? = null) {
        _isExecutingAction.value = executing
        if (feedback != null) {
            _lastActionFeedback.value = feedback
        }
    }

    fun serviceOrNull(): AaZarAccessibilityService? = serviceRef?.get()

    fun performBack(): Boolean = serviceOrNull()?.performBackAction() ?: false

    fun performHome(): Boolean = serviceOrNull()?.performHomeAction() ?: false

    fun performRecents(): Boolean = serviceOrNull()?.performRecentsAction() ?: false

    fun performScroll(forward: Boolean, steps: Int = 1): Boolean =
        serviceOrNull()?.performScrollAction(forward, steps) ?: false

    fun performSwipe(direction: String): Boolean = serviceOrNull()?.performSwipeGesture(direction) ?: false

    fun performTapRatio(xRatio: Float, yRatio: Float): Boolean =
        serviceOrNull()?.performTapGestureRatio(xRatio, yRatio) ?: false

    fun clickNodeByText(targetText: String): Boolean =
        serviceOrNull()?.clickNodeMatchingText(targetText) ?: false

    fun longPressNodeByText(targetText: String): Boolean =
        serviceOrNull()?.longPressNodeMatchingText(targetText) ?: false

    fun performLongPressRatio(xRatio: Float, yRatio: Float): Boolean =
        serviceOrNull()?.performLongPressRatio(xRatio, yRatio) ?: false

    fun clickElementById(elementId: Int): Boolean {
        val el = _liveScreenSnapshot.value?.clickableElements?.firstOrNull { it.id == elementId }
            ?: return false
        return performTapRatio(el.centerXRatio, el.centerYRatio)
    }

    fun moveDotDirectlyTo(target: String, explicitXRatio: Float? = null, explicitYRatio: Float? = null): Boolean {
        if (explicitXRatio != null && explicitYRatio != null) {
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.MoveToRatio(explicitXRatio, explicitYRatio, "Direkt am Ziel")
            )
            return true
        }
        resolveScreenZoneRatio(target)?.let { (xr, yr) ->
            OverlayStateBridge.emitVisualEffect(
                OverlayVisualEffect.MoveToRatio(xr, yr, "Direkt bewegt")
            )
            return true
        }
        return serviceOrNull()?.moveDotDirectlyToTarget(target) ?: false
    }

    suspend fun insertTextIntoBox(textToInsert: String, targetBoxHint: String? = null): TextInsertResult {
        val svc = serviceOrNull()
            ?: return TextInsertResult(false, "Bedienungshilfe ist nicht aktiviert.")
        return svc.insertTextIntoBox(textToInsert, targetBoxHint)
    }

    fun highlightTextOnScreen(targetText: String): HighlightedScreenMatch? =
        serviceOrNull()?.highlightNodeMatchingText(targetText)

    fun captureLiveSnapshotNow(): LiveScreenSnapshot? =
        serviceOrNull()?.refreshAndPublishLiveSnapshot() ?: _liveScreenSnapshot.value

    fun captureVisibleUiSummaryOnRequest(): String? =
        captureLiveSnapshotNow()?.toAiPromptSummary()
            ?: serviceOrNull()?.collectVisibleUiSummary()

    fun captureFullVisibleText(): String? =
        captureLiveSnapshotNow()?.fullTextCombined?.takeIf { it.isNotBlank() }

    fun emergencyStopAllActions() {
        serviceOrNull()?.cancelPendingActions()
        _isExecutingAction.value = false
        _lastActionFeedback.value = "Alle Bedienungshilfe-Aktionen gestoppt."
    }

    fun resolveScreenZoneRatio(rawQuery: String): Pair<Float, Float>? {
        val q = rawQuery.trim().lowercase(Locale.GERMAN)
        // Parse explicit numeric ratio / percentage like "30,70" or "30% 70%"
        val numericTokens = Regex("(\\d{1,3}(?:\\.\\d+)?)\\s*%?")
            .findAll(q)
            .mapNotNull { it.groupValues[1].toFloatOrNull() }
            .toList()
        if (!q.startsWith("#") && numericTokens.size == 2 &&
            (q.contains(",") || q.contains("%") || q.contains("x") || q.contains("y"))
        ) {
            val xr = if (numericTokens[0] > 1f) numericTokens[0] / 100f else numericTokens[0]
            val yr = if (numericTokens[1] > 1f) numericTokens[1] / 100f else numericTokens[1]
            return xr.coerceIn(0.05f, 0.95f) to yr.coerceIn(0.08f, 0.92f)
        }

        val hasTop = q.contains("oben") || q.contains("top")
        val hasBottom = q.contains("unten") || q.contains("bottom")
        val hasLeft = q.contains("links") || q.contains("left")
        val hasRight = q.contains("rechts") || q.contains("right")
        val hasCenter = q.contains("mitte") || q.contains("zentr") || q.contains("center")

        return when {
            hasTop && hasLeft -> 0.14f to 0.14f
            hasTop && hasRight -> 0.86f to 0.14f
            hasBottom && hasLeft -> 0.14f to 0.84f
            hasBottom && hasRight -> 0.86f to 0.84f
            hasTop -> 0.50f to 0.14f
            hasBottom -> 0.50f to 0.84f
            hasLeft && hasCenter -> 0.14f to 0.50f
            hasRight && hasCenter -> 0.86f to 0.50f
            hasLeft -> 0.14f to 0.50f
            hasRight -> 0.86f to 0.50f
            hasCenter -> 0.50f to 0.50f
            else -> null
        }
    }
}
