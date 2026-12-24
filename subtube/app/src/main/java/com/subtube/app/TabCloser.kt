package com.subtube.app

import android.view.accessibility.AccessibilityNodeInfo

/** Finds the buttons a browser offers for closing the current tab. Page content is never searched. */
internal object TabCloser {
    /** View ids of the "how many tabs" button: Chrome and its relatives, Firefox, Samsung, Opera, others. */
    private val TABS_IDS = listOf("tab_switcher_button", "counter_root", "tab_counter", "tabs_button", "tab_button", "tab_count", "toolbar_tab")
    private val TABS_WORDS = Regex("\\btabs?\\b|टैब", RegexOption.IGNORE_CASE)
    private val CLOSE_WORDS = setOf(
        "close tab", "close this tab", "close current tab", "टैब बंद करें", "टैब को बंद करें", "इस टैब को बंद करें", "वर्तमान टैब को बंद करें",
    )

    private fun walk(root: AccessibilityNodeInfo, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 400) {
            val n = queue.removeFirst()
            if (n.className?.contains("WebView") == true) continue
            if (test(n)) return n
            for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let(queue::add)
        }
        return null
    }

    fun tabsButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        walk(root) { n -> n.isLongClickable && TABS_IDS.any { n.viewIdResourceName.orEmpty().substringAfter(":id/") == it } }
            ?: walk(root) { n -> n.isLongClickable && n.contentDescription?.let { TABS_WORDS.containsMatchIn(it) && it.any(Char::isDigit) } == true }

    /** "Close tab" in the menu that holding the tabs button opens. */
    fun closeItem(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        walk(root) { n -> listOf(n.text, n.contentDescription).any { it?.toString()?.trim()?.lowercase() in CLOSE_WORDS } }

    /** The X of a page opened inside another app. */
    fun closeButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        walk(root) { n -> n.isClickable && n.viewIdResourceName.orEmpty().substringAfter(":id/") == "close_button" } ?: closeItem(root)

    fun firstItem(root: AccessibilityNodeInfo): AccessibilityNodeInfo? = walk(root) { it.isClickable && it.childCount <= 4 }

    /** Clicks the node, or the nearest thing around it that takes clicks. */
    fun click(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        var up = 0
        while (n != null && up++ < 5) {
            if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            n = n.parent
        }
        return false
    }
}
