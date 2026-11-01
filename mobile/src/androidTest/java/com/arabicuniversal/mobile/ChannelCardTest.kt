package com.arabicuniversal.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arabicuniversal.core.domain.model.AccessType
import com.arabicuniversal.core.domain.model.Category
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.StreamType
import com.arabicuniversal.mobile.ui.components.ChannelCard
import com.arabicuniversal.mobile.ui.theme.AutTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChannelCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsTitleAndHandlesClick() {
        var clicked = false
        val channel = Channel(
            id = "t", name = "Test Channel", nameAr = "قناة تجريبية",
            categories = setOf(Category.NEWS), access = AccessType.FREE,
            streamType = StreamType.HLS, streamUrl = "https://example.com/a.m3u8",
        )
        compose.setContent { AutTheme { ChannelCard(channel, onClick = { clicked = true }) } }
        val title = if (java.util.Locale.getDefault().language == "ar") "قناة تجريبية" else "Test Channel"
        compose.onNodeWithText(title).assertIsDisplayed().performClick()
        assertTrue(clicked)
    }
}
