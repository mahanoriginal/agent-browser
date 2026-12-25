package com.mahanoriginal.agentbrowser.browser

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.webkit.WebView
import kotlin.math.abs

class AgentWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : WebView(context, attrs) {

    var onPullProgress: ((Float) -> Unit)? = null
    var onPullRefreshTriggered: (() -> Unit)? = null
    var onEdgeSwipeProgress: ((direction: Int, progress: Float) -> Unit)? = null
    var onEdgeSwipeTriggered: ((direction: Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val edgeWidthPx = 28f * density
    private val swipeTriggerPx = 88f * density
    private val pullTriggerPx = 110f * density
    private val touchSlopPx = 12f * density

    private var downX = 0f
    private var downY = 0f
    private var trackingPull = false
    private var trackingEdge = 0
    private var currentPullFraction = 0f
    private var currentEdgeFraction = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                trackingPull = false
                trackingEdge = 0
                currentPullFraction = 0f
                currentEdgeFraction = 0f
                if (downX <= edgeWidthPx && canGoBack()) {
                    trackingEdge = -1
                } else if (downX >= width - edgeWidthPx && canGoForward()) {
                    trackingEdge = 1
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY

                if (trackingEdge != 0) {
                    val validHorizontal = if (trackingEdge == -1) dx > touchSlopPx else dx < -touchSlopPx
                    if (validHorizontal && abs(dx) > abs(dy) * 1.4f) {
                        currentEdgeFraction = (abs(dx) / swipeTriggerPx).coerceIn(0f, 1.2f)
                        onEdgeSwipeProgress?.invoke(trackingEdge, currentEdgeFraction)
                        return true
                    } else if (abs(dy) > touchSlopPx * 1.5f) {
                        trackingEdge = 0
                        onEdgeSwipeProgress?.invoke(0, 0f)
                    }
                } else if (scrollY == 0 && dy > touchSlopPx && dy > abs(dx) * 1.6f) {
                    trackingPull = true
                    currentPullFraction = ((dy - touchSlopPx) / pullTriggerPx).coerceIn(0f, 1.25f)
                    onPullProgress?.invoke(currentPullFraction)
                } else if (trackingPull && dy <= touchSlopPx) {
                    trackingPull = false
                    currentPullFraction = 0f
                    onPullProgress?.invoke(0f)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val isUp = event.actionMasked == MotionEvent.ACTION_UP
                if (trackingEdge != 0) {
                    val dir = trackingEdge
                    val triggered = isUp && currentEdgeFraction >= 0.85f
                    trackingEdge = 0
                    currentEdgeFraction = 0f
                    onEdgeSwipeProgress?.invoke(0, 0f)
                    if (triggered) {
                        onEdgeSwipeTriggered?.invoke(dir)
                        return true
                    }
                }
                if (trackingPull) {
                    val triggered = isUp && currentPullFraction >= 0.9f
                    trackingPull = false
                    currentPullFraction = 0f
                    onPullProgress?.invoke(0f)
                    if (triggered) {
                        onPullRefreshTriggered?.invoke()
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }
}
