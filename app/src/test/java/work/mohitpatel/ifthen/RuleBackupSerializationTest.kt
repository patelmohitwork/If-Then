package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.data.RuleBackupManager
import work.mohitpatel.ifthen.data.catalog.PresetTemplates
import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.ActionStep
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.model.TriggerCondition
import org.junit.Assert.assertEquals
import org.junit.Test

class RuleBackupSerializationTest {

    @Test
    fun jsonExportAndImportRoundTripsCompoundRulesAndRepeatCounts() {
        val loopRule = Rule(
            name = "Loop Rule",
            requireTriggerPassword = true,
            conditions = listOf(TriggerCondition(triggerType = TriggerApiType.SMS_RECEIVED)),
            actions = listOf(
                ActionStep(actionType = ActionApiType.FOR_LOOP, params = mapOf("times" to "4", "delay_sec" to "2", "scope" to "UNTIL_END_FOR")),
                ActionStep(actionType = ActionApiType.VIBRATE_PATTERN, repeatCount = 3, repeatDelaySec = 1),
                ActionStep(
                    actionType = ActionApiType.PLAY_MUSIC_ALARM,
                    params = mapOf(
                        "track_name" to "Morning Song.mp3",
                        "audio_uri" to "content://media/external/audio/media/42",
                        "duration_sec" to "45",
                        "percent" to "90",
                        "loop_music" to "true"
                    )
                ),
                ActionStep(actionType = ActionApiType.END_FOR)
            )
        )
        val presets = PresetTemplates.allPresets() + loopRule
        val json = RuleBackupManager.exportJson(presets)
        val restored = RuleBackupManager.parseJson(json)

        assertEquals(presets.size, restored.size)
        assertEquals(presets[0].name, restored[0].name)
        assertEquals(presets[0].conditions.size, restored[0].conditions.size)
        assertEquals(presets[0].actions.size, restored[0].actions.size)
        assertEquals(presets[1].conditions.map { it.joinOpWithPrevious }, restored[1].conditions.map { it.joinOpWithPrevious })
        assertEquals(presets[1].actions.map { it.joinOpWithPrevious }, restored[1].actions.map { it.joinOpWithPrevious })
        assertEquals(3, restored[2].actions[1].repeatCount)
        assertEquals(1, restored[2].actions[1].repeatDelaySec)
        assertEquals(ActionApiType.PLAY_MUSIC_ALARM, restored[2].actions[2].actionType)
        assertEquals("Morning Song.mp3", restored[2].actions[2].params["track_name"])
        assertEquals("content://media/external/audio/media/42", restored[2].actions[2].params["audio_uri"])
        assertEquals(true, restored[2].requireTriggerPassword)
    }
}
