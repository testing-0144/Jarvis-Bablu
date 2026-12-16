package com.example

import com.example.brain.OfflineCommandParser
import com.example.brain.OfflineMiniModel
import com.example.brain.PromptBuilder
import com.example.data.local.AssistantPreferences
import com.example.data.local.LocationRuleEntity
import com.example.model.ToolName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BabluCoreUnitTest {

    @Test
    fun `prompt builder injects custom assistant name and runtime context`() {
        val prefs = AssistantPreferences(
            assistantName = "Noor",
            ownerName = "Amina",
            monthlyTokenLimit = 100_000L
        )
        val prompt = PromptBuilder.buildOnlineSystemPrompt(
            prefs = prefs,
            inputType = "voice",
            isOnline = true,
            tokensUsedThisMonth = 2500L,
            activeRules = listOf(
                LocationRuleEntity(
                    id = "rule_masjid",
                    name = "Masjid",
                    modeKey = "masjid",
                    latitude = 0.0,
                    longitude = 0.0,
                    radiusMeters = 80,
                    timeWindow = "Prayer",
                    dndOn = true,
                    rejectCallsAutoReply = true,
                    silenceNotifications = true,
                    volumePercent = 0,
                    isActive = true
                )
            )
        )
        assertTrue(prompt.contains("You are Noor, Amina's personal AI assistant"))
        assertTrue(prompt.contains("Tokens used this month: 2500 of limit 100000"))
        assertTrue(prompt.contains("Masjid[dnd=true"))
    }

    @Test
    fun `offline parser handles hinglish call, dnd, rules, notifications, and saf file commands`() {
        val callRes = OfflineCommandParser.parse("Ammi ko call karo", "Bablu", "Boss")
        assertNotNull(callRes.toolCall)
        assertEquals(ToolName.CALL_CONTACT, callRes.toolCall?.tool)
        assertEquals("Ammi", callRes.toolCall?.args?.get("target"))

        val dndRes = OfflineCommandParser.parse("DND on karo", "Bablu", "Boss")
        assertNotNull(dndRes.toolCall)
        assertEquals(ToolName.SET_DND, dndRes.toolCall?.tool)
        assertEquals("true", dndRes.toolCall?.args?.get("enable"))

        val masjidRes = OfflineCommandParser.parse("Masjid mode on karo", "Bablu", "Boss")
        assertNotNull(masjidRes.toolCall)
        assertEquals(ToolName.SET_RULE, masjidRes.toolCall?.tool)
        assertEquals("Masjid", masjidRes.toolCall?.args?.get("target"))

        val notifRes = OfflineCommandParser.parse("Unread notifications padho", "Bablu", "Boss")
        assertNotNull(notifRes.toolCall)
        assertEquals(ToolName.READ_NOTIFICATIONS, notifRes.toolCall?.tool)

        val fileRes = OfflineCommandParser.parse("Search files invoice", "Bablu", "Boss")
        assertNotNull(fileRes.toolCall)
        assertEquals(ToolName.SEARCH_FILES, fileRes.toolCall?.tool)
        assertEquals("invoice", fileRes.toolCall?.args?.get("query"))

        val photoRes = OfflineCommandParser.parse("Share photo masjid", "Bablu", "Boss")
        assertNotNull(photoRes.toolCall)
        assertEquals(ToolName.SEND_PHOTO, photoRes.toolCall?.tool)
        assertEquals("masjid", photoRes.toolCall?.args?.get("query"))
    }

    @Test
    fun `offline mini model classifies core commands and synthesizes briefing`() {
        val callJson = OfflineMiniModel.inferToolJson("please dial phone to Bhai")
        assertTrue(callJson.contains("call_contact"))

        val dndJson = OfflineMiniModel.inferToolJson("phone ko shant silent kar do")
        assertTrue(dndJson.contains("set_dnd"))

        val briefing = OfflineMiniModel.synthesizeOfflineBriefing(
            assistantName = "Sathi",
            ownerName = "Boss",
            locationLabel = "Ghar",
            tokensRemaining = 45000L,
            notifCount = 3,
            tasksDue = listOf("Fajr Reminder (05:15)")
        )
        assertTrue(briefing.contains("Sathi"))
        assertTrue(briefing.contains("Boss"))
        assertTrue(briefing.contains("3 notifications"))
        assertTrue(briefing.contains("Fajr Reminder"))
    }
}
