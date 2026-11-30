package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.ui.screens.SearchInputBarRow
import com.example.ui.theme.ArshadCollectionTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class SearchBarAlignmentTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun searchBarAndFilterButton_haveExactSameHeightAndVerticalAlignment_withEmptyAndNonEmptyQuery() {
    var query by mutableStateOf("")

    composeTestRule.setContent {
      ArshadCollectionTheme(darkTheme = true) {
        // Constrain to narrow width (360.dp) to verify long placeholder stays single-line
        Box(modifier = Modifier.width(360.dp)) {
          SearchInputBarRow(
            searchQuery = query,
            isFilterActive = false,
            onQueryChange = { query = it },
            onClearClick = { query = "" },
            onFilterClick = {}
          )
        }
      }
    }

    composeTestRule.waitForIdle()

    val searchBoundsEmpty = composeTestRule.onNodeWithTag("search_input_bar").getBoundsInRoot()
    val filterBoundsEmpty = composeTestRule.onNodeWithTag("search_filter_button").getBoundsInRoot()

    val searchHeightEmpty = (searchBoundsEmpty.bottom - searchBoundsEmpty.top).value
    val filterHeightEmpty = (filterBoundsEmpty.bottom - filterBoundsEmpty.top).value

    assertEquals("Filter button height should be 52.dp", 52f, filterHeightEmpty, 0.5f)
    assertEquals("Search bar height must match filter button height", filterHeightEmpty, searchHeightEmpty, 0.5f)
    assertEquals("Search bar top must align with filter button top", filterBoundsEmpty.top.value, searchBoundsEmpty.top.value, 0.5f)
    assertEquals("Search bar bottom must align with filter button bottom", filterBoundsEmpty.bottom.value, searchBoundsEmpty.bottom.value, 0.5f)

    // Verify entering long text and showing clear button keeps exact height and alignment
    composeTestRule.onNodeWithTag("search_input_bar").performTextInput("Royal Bridal Embroidered Suit")
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("search_clear_button").assertIsDisplayed()

    val searchBoundsFilled = composeTestRule.onNodeWithTag("search_input_bar").getBoundsInRoot()
    val filterBoundsFilled = composeTestRule.onNodeWithTag("search_filter_button").getBoundsInRoot()

    val searchHeightFilled = (searchBoundsFilled.bottom - searchBoundsFilled.top).value
    val filterHeightFilled = (filterBoundsFilled.bottom - filterBoundsFilled.top).value

    assertEquals("Search bar height must stay 52.dp when text is entered", filterHeightFilled, searchHeightFilled, 0.5f)
    assertEquals("Search bar top must stay aligned when text is entered", filterBoundsFilled.top.value, searchBoundsFilled.top.value, 0.5f)
    assertEquals("Search bar bottom must stay aligned when text is entered", filterBoundsFilled.bottom.value, searchBoundsFilled.bottom.value, 0.5f)

    composeTestRule.onNodeWithTag("search_clear_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals("", query)
  }
}
