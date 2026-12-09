package com.novacain.arc.ui

import com.novacain.arc.ui.screens.SideKeyPosition
import com.novacain.arc.ui.screens.sideKeyAction
import com.novacain.arc.ui.screens.sideKeyPositions
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SideKeySettingsTest {
    @Test
    fun calibrationPreservesPartialLegacyPositionsAndClampsNewOnes() {
        val legacy = JSONObject("""{"positions":[{"right":true,"y":0.25},{"y":0.5}]}""")
        val prefs = JSONObject().put("positions", """[{"y":0.31},null,{"right":false,"y":1.5}]""")
        assertEquals(
            listOf(SideKeyPosition(true, .31f), SideKeyPosition(false, .50f),
                SideKeyPosition(false, .96f), SideKeyPosition(true, .60f)),
            sideKeyPositions(prefs, legacy),
        )
    }

    @Test
    fun allPrimaryActionsHaveIndividualLabelsAndDescriptions() {
        val ids = listOf("stock", "none", "torch", "screenshot", "camera", "media", "player", "battery", "ringer")
        val actions = ids.map(::sideKeyAction)
        assertEquals(ids, actions.map { it.id })
        assertEquals(ids.size, actions.map { it.label }.distinct().size)
        assertTrue(actions.all { it.description.isNotBlank() })
    }
}
