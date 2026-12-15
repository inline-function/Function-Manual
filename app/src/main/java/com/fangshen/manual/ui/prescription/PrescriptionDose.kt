package com.fangshen.manual.ui.prescription

import com.fangshen.manual.core.formatDoseBD
import com.fangshen.manual.data.entity.EntryEntity
import com.fangshen.manual.model.DoseUnit
import com.fangshen.manual.model.DrugInfo
import com.fangshen.manual.model.Prescription
import com.fangshen.manual.model.effectiveRoutes
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.util.Locale

/** 从处方剂量文本解析出的数值与单位；[unit] 为 null 时表示应使用药物自身单位。 */
data class ParsedPrescriptionDose(
    val amount: BigDecimal,
    val unit: DoseUnit?,
)

/** 一次点击处方后待写入的服药记录，以及无法写入的条目。 */
data class PrescriptionDosePlan(
    val entries: List<EntryEntity>,
    val missingDrugs: List<String>,
    val invalidDoses: List<String>,
)

private val DOSE_TEXT = Regex("""^\s*([0-9]+(?:\.[0-9]+)?|\.[0-9]+)\s*([^\s,，;；()（）]*)""")
private val COMMA_DECIMAL = Regex("""\d,\d""")

private val MG_PER_UNIT = mapOf(
    DoseUnit.MG to BigDecimal.ONE,
    DoseUnit.G to BigDecimal("1000"),
    DoseUnit.MCG to BigDecimal("0.001"),
)

/**
 * 解析处方中的自由文本剂量，例如 "50 mg"、"0.5克"、"250 μg"。
 * 只写数字时返回的 [ParsedPrescriptionDose.unit] 为 null，由调用方按药物自身单位解释；
 * 写了无法识别的单位（如 "1 片"）时返回 null，避免把片数误当成毫克数。
 */
fun parsePrescriptionDose(text: String): ParsedPrescriptionDose? {
    val normalized = Normalizer.normalize(text.trim(), Normalizer.Form.NFKC)
    // 不把 "50,5" 或 "1,000" 截成 50 / 1；不确定的写法留给用户改成明确的单位格式。
    if (COMMA_DECIMAL.containsMatchIn(normalized)) return null
    val match = DOSE_TEXT.find(normalized) ?: return null
    val amount = match.groupValues[1].toBigDecimalOrNull() ?: return null
    if (amount <= BigDecimal.ZERO) return null
    val unitToken = match.groupValues[2].takeWhile { it.isLetter() }.lowercase(Locale.ROOT)
    val unit = when (unitToken) {
        "" -> null
        "mg", "毫克" -> DoseUnit.MG
        "g", "克" -> DoseUnit.G
        "mcg", "ug", "μg", "微克" -> DoseUnit.MCG
        else -> return null
    }
    return ParsedPrescriptionDose(amount, unit)
}

private fun convertDose(amount: BigDecimal, from: DoseUnit, to: DoseUnit): BigDecimal {
    if (from == to) return amount
    return amount.multiply(MG_PER_UNIT.getValue(from))
        .divide(MG_PER_UNIT.getValue(to), 12, RoundingMode.HALF_UP)
}

/**
 * 把一份处方转换为当前时刻的 DOSE 条目。
 * 剂量统一换算成药物自身单位（首页的浓度与效应引擎都按该单位读取），
 * 默认使用该药声明的首个给药途径；找不到药名或剂量无法解析的条目会被跳过并报告。
 */
fun buildPrescriptionDosePlan(
    prescription: Prescription,
    catalog: List<DrugInfo>,
    now: Long,
): PrescriptionDosePlan {
    val entries = mutableListOf<EntryEntity>()
    val missingDrugs = mutableListOf<String>()
    val invalidDoses = mutableListOf<String>()
    val prescriptionName = prescription.name.trim().ifEmpty { "未命名处方" }

    for (row in prescription.drugs) {
        val name = row.name.trim()
        if (name.isEmpty()) continue
        val drug = catalog.firstOrNull { it.name == name }
        if (drug == null) {
            missingDrugs += name
            continue
        }
        val parsed = parsePrescriptionDose(row.dose)
        if (parsed == null) {
            val shownDose = row.dose.trim()
            invalidDoses += if (shownDose.isEmpty()) "$name（未填剂量）" else "$name（$shownDose）"
            continue
        }
        val amount = convertDose(parsed.amount, parsed.unit ?: drug.doseUnit, drug.doseUnit)
        if (amount <= BigDecimal.ZERO) {
            invalidDoses += "$name（${row.dose.trim()}）"
            continue
        }
        entries += EntryEntity(
            type = "DOSE",
            title = drug.name,
            content = "来自处方「$prescriptionName」",
            drugId = drug.id,
            doseAmount = formatDoseBD(amount),
            doseUnit = drug.doseUnit.name,
            route = drug.effectiveRoutes().first().name,
            attachmentUri = null,
            durationMs = null,
            eventTime = now,
            notify = false,
            createdAt = now,
            updatedAt = now,
        )
    }
    return PrescriptionDosePlan(entries, missingDrugs, invalidDoses)
}
