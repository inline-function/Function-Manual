package com.fangshen.manual.ui.prescription

import com.fangshen.manual.model.DoseUnit
import com.fangshen.manual.model.DrugCatalog
import com.fangshen.manual.model.Prescription
import com.fangshen.manual.model.PrescriptionDrug
import com.fangshen.manual.model.effectiveRoutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class PrescriptionDoseTest {

    @Test
    fun parsesCommonDoseTextUnits() {
        assertEquals(BigDecimal("50"), parsePrescriptionDose("50 mg")?.amount)
        assertEquals(DoseUnit.MG, parsePrescriptionDose("50 毫克")?.unit)
        assertEquals(DoseUnit.G, parsePrescriptionDose("0.5克")?.unit)
        assertEquals(DoseUnit.MCG, parsePrescriptionDose("250 μg")?.unit)
        assertEquals(DoseUnit.MCG, parsePrescriptionDose("250mcg")?.unit)
        assertEquals(DoseUnit.MG, parsePrescriptionDose("５０ｍｇ")?.unit)
    }

    @Test
    fun numberWithoutUnitUsesDrugUnit() {
        assertEquals(BigDecimal("37.5"), parsePrescriptionDose("37.5")?.amount)
        assertNull(parsePrescriptionDose("37.5")?.unit)
    }

    @Test
    fun rejectsInvalidDoseText() {
        assertNull(parsePrescriptionDose(""))
        assertNull(parsePrescriptionDose("0 mg"))
        assertNull(parsePrescriptionDose("-5 mg"))
        assertNull(parsePrescriptionDose("1 片"))
        assertNull(parsePrescriptionDose("50,5 mg"))
    }

    @Test
    fun convertsPrescriptionDoseToDrugUnitAndCreatesDoseEntry() {
        val drug = DrugCatalog.byBuiltinKey("fluvoxamine")!!
        val plan = buildPrescriptionDosePlan(
            Prescription("测试处方", listOf(PrescriptionDrug("氟伏沙明", "0.05 g")), emptyList()),
            DrugCatalog.all,
            now = 123L,
        )

        assertEquals(1, plan.entries.size)
        val entry = plan.entries.single()
        assertEquals("DOSE", entry.type)
        assertEquals("氟伏沙明", entry.title)
        assertEquals(drug.id, entry.drugId)
        assertEquals("50", entry.doseAmount)
        assertEquals(DoseUnit.MG.name, entry.doseUnit)
        assertEquals(drug.effectiveRoutes().first().name, entry.route)
        assertEquals(123L, entry.eventTime)
        assertEquals("来自处方「测试处方」", entry.content)
        assertTrue(plan.missingDrugs.isEmpty())
        assertTrue(plan.invalidDoses.isEmpty())
    }

    @Test
    fun reportsUnknownDrugsAndInvalidDosesWithoutAffectingValidRows() {
        val plan = buildPrescriptionDosePlan(
            Prescription(
                "部分可用",
                listOf(
                    PrescriptionDrug("氟伏沙明", "50 毫克"),
                    PrescriptionDrug("不存在的药", "10 mg"),
                    PrescriptionDrug("舍曲林", "1 片"),
                ),
                emptyList(),
            ),
            DrugCatalog.all,
            now = 456L,
        )

        assertEquals(1, plan.entries.size)
        assertEquals("氟伏沙明", plan.entries.single().title)
        assertEquals(listOf("不存在的药"), plan.missingDrugs)
        assertEquals(listOf("舍曲林（1 片）"), plan.invalidDoses)
    }
}
