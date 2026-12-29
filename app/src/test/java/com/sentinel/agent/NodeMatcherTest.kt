package com.sentinel.agent

import com.sentinel.agent.core.RectBounds
import com.sentinel.agent.core.UiNodeSnapshot
import com.sentinel.agent.nlp.NodeMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NodeMatcherTest {

    private val nodes = listOf(
        UiNodeSnapshot(
            index = 0,
            packageName = "com.android.settings",
            viewId = "com.android.settings:id/search_action_bar",
            className = "android.widget.LinearLayout",
            text = "Search settings",
            isClickable = true,
            bounds = RectBounds(32, 120, 1048, 240)
        ),
        UiNodeSnapshot(
            index = 1,
            packageName = "com.android.settings",
            viewId = "android:id/title",
            className = "android.widget.TextView",
            text = "Display",
            isClickable = false,
            bounds = RectBounds(180, 420, 500, 490)
        ),
        UiNodeSnapshot(
            index = 2,
            packageName = "com.android.settings",
            viewId = "com.android.settings:id/display_row",
            className = "android.widget.FrameLayout",
            contentDescription = "Display brightness and dark theme",
            isClickable = true,
            bounds = RectBounds(0, 400, 1080, 560)
        ),
        UiNodeSnapshot(
            index = 3,
            packageName = "com.android.settings",
            viewId = "com.android.settings:id/query_input",
            className = "android.widget.EditText",
            hintText = "Type search query",
            isEditable = true,
            isFocused = true,
            bounds = RectBounds(80, 120, 960, 220)
        ),
        UiNodeSnapshot(
            index = 4,
            packageName = "com.android.settings",
            viewId = "com.android.settings:id/disabled_btn",
            className = "android.widget.Button",
            text = "Reset",
            isEnabled = false,
            isClickable = true,
            bounds = RectBounds(100, 900, 400, 1000)
        )
    )

    @Test
    fun matchesExactIndexFirst() {
        val hit = NodeMatcher.findBestNode(nodes, targetText = "Wrong", nodeIndex = 1)
        assertNotNull(hit)
        assertEquals(1, hit?.node?.index)
    }

    @Test
    fun matchesExactTextOverPartialDescription() {
        val hit = NodeMatcher.findBestNode(nodes, targetText = "Display")
        assertNotNull(hit)
        assertEquals(1, hit?.node?.index)
    }

    @Test
    fun matchesViewId() {
        val hit = NodeMatcher.findBestNode(nodes, viewId = "search_action_bar")
        assertNotNull(hit)
        assertEquals(0, hit?.node?.index)
    }

    @Test
    fun filtersEditableNodesForTextEntry() {
        val hit = NodeMatcher.findBestNode(nodes, targetText = "search", requireEditable = true)
        assertNotNull(hit)
        assertEquals(3, hit?.node?.index)
    }

    @Test
    fun skipsDisabledNonEditableNodes() {
        val hit = NodeMatcher.findBestNode(nodes, targetText = "Reset")
        assertNull(hit)
    }

    @Test
    fun matchesFuzzyTokenOverlap() {
        val hit = NodeMatcher.findBestNode(nodes, targetText = "dark theme brightness")
        assertNotNull(hit)
        assertEquals(2, hit?.node?.index)
    }
}
