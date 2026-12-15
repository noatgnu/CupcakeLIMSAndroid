package info.proteo.cupcakelims.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MissingResourceBadgeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsNameAndExplainsOnTap() {
        composeRule.setContent { MissingResourceBadge(kind = "Reagent", name = "Rab10 antibody") }

        composeRule.onNodeWithText("Rab10 antibody · Missing").assertIsDisplayed()
        composeRule.onNodeWithTag("missingResourceBadge").performClick()
        composeRule.onNodeWithText("This reagent is no longer available to you", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.onNodeWithText("This reagent is no longer available to you", substring = true).assertDoesNotExist()
    }

    @Test
    fun fallsBackToKindWhenNameIsUnknown() {
        composeRule.setContent { MissingResourceBadge(kind = "Project") }

        composeRule.onNodeWithText("Missing project").assertIsDisplayed()
    }
}
