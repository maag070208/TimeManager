package com.axzydev.checklab.payroll

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.approvals.ListFrame
import com.axzydev.checklab.approvals.ListState
import com.axzydev.checklab.approvals.ListViewModel
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.network.apiCall
import com.axzydev.checklab.core.share.SharePayload
import com.axzydev.checklab.core.share.rememberSharer
import com.axzydev.checklab.core.time.formatMinutes
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.navigation.Avatar
import com.axzydev.checklab.people.Named
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.math.roundToLong
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data class Totals(
    val workedMin: Int = 0,
    val scheduledMin: Int = 0,
    val extraMin: Int = 0,
    val approvedExtraMin: Int = 0,
    val pendingExtraMin: Int = 0,
    val missingMin: Int = 0,
    val absences: Int = 0,
)

@Serializable
data class Position(val name: String, val dailySalary: Double = 0.0, val sbcDaily: Double? = null)

@Serializable
data class WeekRow(
    val userId: String,
    val name: String,
    val employeeNumber: String? = null,
    val clockNumbers: List<String> = emptyList(),
    val departmentId: String? = null,
    val departmentName: String? = null,
    val payrollPosition: Position? = null,
    val totals: Totals = Totals(),
)

@Serializable
data class WeekRange(val days: List<String> = emptyList())

@Serializable
data class WeekSummary(
    val workedMin: Int = 0,
    val extraMin: Int = 0,
    val approvedExtraMin: Int = 0,
    val pendingExtraMin: Int = 0,
    val absences: Int = 0,
    val people: Int = 0,
    val weeklySalaryCost: Double = 0.0,
    val dailySalaryTotal: Double = 0.0,
)

@Serializable
data class WeekReport(val range: WeekRange = WeekRange(), val rows: List<WeekRow> = emptyList(), val summary: WeekSummary = WeekSummary())

@Serializable
data class ReviewEntry(
    val departmentId: String? = null,
    val departmentName: String? = null,
    val bulk: Boolean = false,
    val reviewedAt: String? = null,
    val reviewedBy: Named? = null,
)

@Serializable
data class Closure(
    val weekStart: String,
    val closed: Boolean = false,
    val closedAt: String? = null,
    val closedBy: Named? = null,
    val reopenedAt: String? = null,
    val reopenedBy: Named? = null,
    val snapshot: JsonObject? = null,
    val reviews: List<ReviewEntry> = emptyList(),
)

@Serializable
data class ReviewState(
    val weekStart: String,
    val closed: Boolean = false,
    val closure: Closure? = null,
    val reviews: List<ReviewEntry> = emptyList(),
)

@Serializable
data class WeekQuery(val date: String)

@Serializable
data class SetReview(val weekStart: String, val departmentId: String?, val reviewed: Boolean)

@Serializable
data class CloseWeek(val weekStart: String, val departmentIds: List<String?>, val snapshot: JsonObject)

@Serializable
data class Reopen(val weekStart: String)

@Serializable
data class PayrollPosition(
    val id: String,
    val name: String,
    val jobTitle: String? = null,
    val dailySalary: Double = 0.0,
    val sbcDaily: Double? = null,
    val active: Boolean = true,
    val employees: List<Named> = emptyList(),
)

@Serializable
data class PositionInput(val name: String, val jobTitle: String? = null, val dailySalary: Double, val sbcDaily: Double? = null)

@Serializable
data class PositionActive(val active: Boolean)

@Serializable
data class PositionEdit(val name: String, val jobTitle: String? = null, val dailySalary: Double, val sbcDaily: Double? = null)

@Serializable
data class AssignInput(val userIds: List<String>)

/** Persona del directorio para asignar un puesto de nómina (`GET users/employees`). */
@Serializable
data class PayrollEmployee(
    val id: String,
    val name: String,
    val employeeNumber: String? = null,
    val jobTitle: String? = null,
    val department: Named? = null,
    val active: Boolean = true,
)

private fun JsonObjectBuilder.putNullableNumber(key: String, value: Double?) {
    if (value == null) put(key, JsonNull) else put(key, value)
}

private fun JsonObjectBuilder.putNullableElement(key: String, value: JsonElement?) {
    if (value == null) put(key, JsonNull) else put(key, value)
}

class PayrollApi(private val client: HttpClient) {
    suspend fun week(date: String): WeekReport = apiCall { client.post("schedules/weekly-attendance") { setBody(WeekQuery(date)) } }
    suspend fun reviewState(weekStart: String): ReviewState = apiCall { client.get("schedules/payroll/review-state") { parameter("weekStart", weekStart) } }
    /**
     * `departmentId` es obligatorio en `PayrollReviewUpsertDto` aunque admita null (el grupo "Sin
     * departamento"). `ApiJson` omite los null, así que el cuerpo se arma con el null explícito.
     */
    suspend fun setReview(r: SetReview): ReviewState = apiCall {
        client.put("schedules/payroll/reviews") {
            setBody(
                buildJsonObject {
                    put("weekStart", r.weekStart)
                    put("departmentId", r.departmentId)
                    put("reviewed", r.reviewed)
                },
            )
        }
    }
    suspend fun close(c: CloseWeek): ReviewState = apiCall { client.post("schedules/payroll/close") { setBody(c) } }
    suspend fun reopen(weekStart: String): ReviewState = apiCall { client.post("schedules/payroll/reopen") { setBody(Reopen(weekStart)) } }
    suspend fun closures(): List<Closure> = apiCall { client.get("schedules/payroll/closures") }
    suspend fun positions(): List<PayrollPosition> = apiCall { client.get("payroll/positions") }
    suspend fun createPosition(p: PositionInput): JsonObject = apiCall { client.post("payroll/positions") { setBody(p) } }
    suspend fun updatePosition(id: String, p: PositionEdit): JsonObject = apiCall {
        client.patch("payroll/positions/$id") {
            setBody(
                buildJsonObject {
                    put("name", p.name)
                    put("jobTitle", p.jobTitle)
                    put("dailySalary", p.dailySalary)
                    put("sbcDaily", p.sbcDaily)
                },
            )
        }
    }
    suspend fun setPositionActive(id: String, active: Boolean): JsonObject = apiCall { client.patch("payroll/positions/$id") { setBody(PositionActive(active)) } }
    suspend fun assignPosition(id: String, userIds: List<String>): JsonObject = apiCall { client.put("payroll/positions/$id/assign") { setBody(AssignInput(userIds)) } }
    suspend fun settings(): PayrollSettings = apiCall { client.get("payroll/settings") }
    /** El DTO es estricto y la app serializa sin valores por defecto: el cuerpo va completo, con null explícito. */
    suspend fun updateSettings(s: PayrollSettings): PayrollSettings = apiCall {
        client.put("payroll/settings") {
            setBody(
                buildJsonObject {
                    put("currency", s.currency)
                    putNullableNumber("defaultDailySalary", s.defaultDailySalary)
                    putNullableNumber("sbcDaily", s.sbcDaily)
                    putNullableNumber("umaDaily", s.umaDaily)
                    put("overtimeHourlyDivisor", s.overtimeHourlyDivisor)
                    put("overtimeDoubleHoursPerWeek", s.overtimeDoubleHoursPerWeek)
                    put("overtimeDoubleMultiplier", s.overtimeDoubleMultiplier)
                    put("overtimeTripleMultiplier", s.overtimeTripleMultiplier)
                    put("aguinaldoDays", s.aguinaldoDays)
                    put("aguinaldoExemptUmas", s.aguinaldoExemptUmas)
                    put("vacationPremiumPct", s.vacationPremiumPct)
                    put("primaVacacionalExemptUmas", s.primaVacacionalExemptUmas)
                    putNullableNumber("valesMonthly", s.valesMonthly)
                    putNullableNumber("valesExemptMonthly", s.valesExemptMonthly)
                    putNullableNumber("fondoAhorroPct", s.fondoAhorroPct)
                    putNullableNumber("fondoAhorroCapMonthly", s.fondoAhorroCapMonthly)
                    putNullableNumber("fondoAhorroExemptMonthly", s.fondoAhorroExemptMonthly)
                    put("ptuRatePct", s.ptuRatePct)
                    put("isrEnabled", s.isrEnabled)
                    putNullableElement(
                        "isrBrackets",
                        s.isrBrackets?.let { brackets ->
                            JsonArray(
                                brackets.map { b ->
                                    buildJsonObject {
                                        put("lower", b.lower)
                                        put("fixed", b.fixed)
                                        put("rate", b.rate)
                                    }
                                },
                            )
                        },
                    )
                    putNullableNumber("isrSubsidyMonthly", s.isrSubsidyMonthly)
                    put("imssEnabled", s.imssEnabled)
                    putNullableElement(
                        "imssRates",
                        s.imssRates?.let { rates ->
                            JsonArray(
                                rates.map { r ->
                                    buildJsonObject {
                                        put("key", r.key)
                                        put("label", r.label)
                                        put("workerPct", r.workerPct)
                                        put("employerPct", r.employerPct)
                                    }
                                },
                            )
                        },
                    )
                    put("primaAntiguedadDaysPerYear", s.primaAntiguedadDaysPerYear)
                    putNullableNumber("primaAntiguedadCapDaily", s.primaAntiguedadCapDaily)
                    put("severanceMonths", s.severanceMonths)
                    put("severanceDaysPerYear", s.severanceDaysPerYear)
                },
            )
        }
    }
    suspend fun calculate(input: PayrollCalculate): PayrollCalculation = apiCall { client.post("payroll/calculate") { setBody(input) } }
    suspend fun employees(): List<PayrollEmployee> = apiCall { client.get("users/employees") { parameter("includeInactive", "true") } }
}

fun money(v: Double): String {
    val cents = (v * 100).roundToLong()
    val whole = (cents / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    return "$$whole.${(cents % 100).toString().padStart(2, '0')}"
}

/** Minutos → horas decimales con dos decimales (`8.55`), la misma cifra del CSV web. */
fun hoursDecimal(minutes: Int): String {
    val hundredths = (minutes.coerceAtLeast(0) * 100 + 30) / 60
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}

private fun csvCell(value: Any?): String = "\"${(value?.toString() ?: "").replace("\"", "\"\"")}\""

private fun csvRow(cells: List<Any?>): String = cells.joinToString(",") { csvCell(it) }

data class PayrollWeek(val report: WeekReport, val review: ReviewState)

/** Departamento de la pre-nómina: sus personas y si ya se revisó. */
data class DeptGroup(val id: String?, val name: String, val rows: List<WeekRow>, val reviewed: Boolean)

fun PayrollWeek.groups(): List<DeptGroup> = report.rows.groupBy { it.departmentId }.map { (id, rows) ->
    DeptGroup(id, rows.first().departmentName ?: "Sin departamento", rows.sortedBy { it.name }, review.reviews.any { it.departmentId == id })
}.sortedBy { it.name }

/** Totales de un departamento, tal como se guardan en la fotografía del cierre. */
data class DeptCost(
    val id: String?,
    val name: String,
    val people: Int,
    val normalMin: Int,
    val extraMin: Int,
    val approvedExtraMin: Int,
    val absences: Int,
    val weeklyCost: Double,
)

fun WeekReport.departmentTotals(): List<DeptCost> = rows.groupBy { it.departmentId }.map { (id, group) ->
    DeptCost(
        id = id,
        name = group.first().departmentName ?: "Sin departamento",
        people = group.size,
        normalMin = group.sumOf { (it.totals.workedMin - it.totals.extraMin).coerceAtLeast(0) },
        extraMin = group.sumOf { it.totals.extraMin },
        approvedExtraMin = group.sumOf { it.totals.approvedExtraMin },
        absences = group.sumOf { it.totals.absences },
        weeklyCost = group.sumOf { (it.payrollPosition?.dailySalary ?: 0.0) * 7 },
    )
}.sortedBy { it.name }

/**
 * Snapshot del cierre con la misma forma que guarda la web:
 * `summary`, `departments` y el detalle `people[]`.
 */
fun PayrollWeek.snapshot(): JsonObject = buildJsonObject {
    put(
        "summary",
        buildJsonObject {
            put("people", report.summary.people)
            put("workedMin", report.summary.workedMin)
            put("extraMin", report.summary.extraMin)
            put("approvedExtraMin", report.summary.approvedExtraMin)
            put("pendingExtraMin", report.summary.pendingExtraMin)
            put("absences", report.summary.absences)
            put("weeklySalaryCost", report.summary.weeklySalaryCost)
        },
    )
    put(
        "departments",
        JsonArray(
            report.departmentTotals().map { d ->
                buildJsonObject {
                    if (d.id != null) put("departmentId", d.id) else put("departmentId", JsonNull)
                    put("name", d.name)
                    put("people", d.people)
                    put("normalMin", d.normalMin)
                    put("extraMin", d.extraMin)
                    put("approvedExtraMin", d.approvedExtraMin)
                    put("absences", d.absences)
                }
            },
        ),
    )
    put(
        "people",
        JsonArray(
            report.rows.map { r ->
                buildJsonObject {
                    put("name", r.name)
                    put("clock", r.clockNumbers.joinToString(", ").ifBlank { r.employeeNumber.orEmpty() })
                    if (r.departmentId != null) put("departmentId", r.departmentId) else put("departmentId", JsonNull)
                    put("workedMin", r.totals.workedMin)
                    put("extraMin", r.totals.extraMin)
                    put("approvedExtraMin", r.totals.approvedExtraMin)
                    put("absences", r.totals.absences)
                }
            },
        ),
    )
}

/** CSV de la pre-nómina semanal: una fila por persona y el total al cierre. */
fun payrollCsv(report: WeekReport): String {
    val lines = mutableListOf(
        csvRow(listOf("Departamento", "Persona", "Número", "Puesto de nómina", "Salario diario", "Trabajado (h)", "Extra (h)", "Extra aprobado (h)", "Faltas", "Costo semanal")),
    )
    report.rows.sortedWith(compareBy({ it.departmentName.orEmpty() }, { it.name })).forEach { r ->
        lines += csvRow(
            listOf(
                r.departmentName ?: "Sin departamento",
                r.name,
                r.clockNumbers.joinToString(", ").ifBlank { r.employeeNumber.orEmpty() },
                r.payrollPosition?.name.orEmpty(),
                r.payrollPosition?.dailySalary?.let(::money).orEmpty(),
                hoursDecimal(r.totals.workedMin),
                hoursDecimal(r.totals.extraMin),
                hoursDecimal(r.totals.approvedExtraMin),
                r.totals.absences,
                r.payrollPosition?.let { money(it.dailySalary * 7) }.orEmpty(),
            ),
        )
    }
    val s = report.summary
    lines += csvRow(
        listOf(
            "Total", "", "", "", "",
            hoursDecimal(s.workedMin),
            hoursDecimal(s.extraMin),
            hoursDecimal(s.approvedExtraMin),
            s.absences,
            money(s.weeklySalaryCost),
        ),
    )
    return "\uFEFF" + lines.joinToString("\r\n")
}

/** Resumen en texto de la pre-nómina, para compartir por mensajería. */
fun payrollSummaryText(report: WeekReport, review: ReviewState): String {
    val days = report.range.days
    val s = report.summary
    val state = when {
        review.closed -> "Cerrada"
        review.reviews.isNotEmpty() -> "En revisión (${review.reviews.size} departamento${if (review.reviews.size == 1) "" else "s"})"
        else -> "Abierta"
    }
    return buildString {
        appendLine("Pre-nómina · ${days.firstOrNull().orEmpty()} al ${days.lastOrNull().orEmpty()}")
        appendLine("Estado: $state")
        appendLine("Personas: ${s.people}")
        appendLine("Trabajado: ${formatMinutes(s.workedMin)}")
        appendLine("Extra aprobado: ${formatMinutes(s.approvedExtraMin)} · pendiente: ${formatMinutes(s.pendingExtraMin)}")
        appendLine("Faltas: ${s.absences}")
        appendLine("Costo semanal: ${money(s.weeklySalaryCost)}")
        appendLine()
        appendLine("Por departamento")
        report.departmentTotals().forEach { d ->
            appendLine("- ${d.name}: ${d.people} persona${if (d.people == 1) "" else "s"} · ${formatMinutes(d.workedMin())} · extra ${formatMinutes(d.approvedExtraMin)} · faltas ${d.absences}")
        }
    }.trimEnd()
}

private fun DeptCost.workedMin(): Int = normalMin + extraMin

/** CSV del cierre guardado: usa la fotografía (`snapshot`) y cae al resumen si no hay personas. */
fun closureCsv(closure: Closure): String {
    val snapshot = closure.snapshot
    val summary = snapshot?.get("summary") as? JsonObject
    val departments = snapshot?.objects("departments").orEmpty()
    val people = snapshot?.objects("people").orEmpty()
    val lines = mutableListOf<String>()
    lines += csvRow(listOf("Semana", closure.weekStart, if (closure.closed) "Cerrada" else "Reabierta"))
    if (people.isNotEmpty()) {
        lines += csvRow(listOf("Departamento", "Persona", "Código", "Trabajado (h)", "Extra (h)", "Extra aprobado (h)", "Faltas"))
        departments.forEach { dept ->
            val deptId = dept["departmentId"]
            people.filter { it["departmentId"] == deptId }.forEach { person ->
                lines += csvRow(
                    listOf(
                        dept.text("name"),
                        person.text("name"),
                        person.text("clock"),
                        hoursDecimal(person.integer("workedMin")),
                        hoursDecimal(person.integer("extraMin")),
                        hoursDecimal(person.integer("approvedExtraMin")),
                        person.integer("absences"),
                    ),
                )
            }
        }
    } else {
        lines += csvRow(listOf("Departamento", "Personas", "Trabajado (h)", "Extra (h)", "Extra aprobado (h)", "Faltas"))
        departments.forEach { dept ->
            lines += csvRow(
                listOf(
                    dept.text("name"),
                    dept.integer("people"),
                    hoursDecimal(dept.integer("normalMin") + dept.integer("extraMin")),
                    hoursDecimal(dept.integer("extraMin")),
                    hoursDecimal(dept.integer("approvedExtraMin")),
                    dept.integer("absences"),
                ),
            )
        }
    }
    if (summary != null) {
        lines += csvRow(
            listOf(
                "Total", "", "",
                hoursDecimal(summary.integer("workedMin")),
                hoursDecimal(summary.integer("extraMin")),
                hoursDecimal(summary.integer("approvedExtraMin")),
                summary.integer("absences"),
            ),
        )
    }
    return "\uFEFF" + lines.joinToString("\r\n")
}

private fun JsonObject.objects(key: String): List<JsonObject> =
    (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonObject.integer(key: String): Int = (this[key] as? JsonPrimitive)?.intOrNull ?: 0

/** Pedido de contenido para compartir; [seq] avisa a la pantalla de cada pedido nuevo. */
data class PayrollShare(
    val seq: Int = 0,
    val payload: SharePayload? = null,
    val error: String? = null,
)

class PayrollViewModel(private val api: PayrollApi, today: () -> kotlinx.datetime.LocalDate) : ListViewModel<PayrollWeek>() {
    var date: String = today().toString()
        private set

    private var lastWeek: PayrollWeek? = null
    private val _share = kotlinx.coroutines.flow.MutableStateFlow(PayrollShare())
    val share: kotlinx.coroutines.flow.StateFlow<PayrollShare> = _share

    override suspend fun fetch(): PayrollWeek {
        val report = api.week(date)
        val weekStart = report.range.days.firstOrNull() ?: date
        return PayrollWeek(report, api.reviewState(weekStart)).also { lastWeek = it }
    }

    fun shift(weeks: Int) {
        date = LocalDate.parse(date).let { if (weeks > 0) it.plus(DatePeriod(days = 7)) else it.minus(DatePeriod(days = 7)) }.toString()
        load()
    }

    fun review(week: PayrollWeek, g: DeptGroup, reviewed: Boolean) =
        act(if (reviewed) "${g.name}: revisado." else "${g.name}: revisión quitada.") { api.setReview(SetReview(week.review.weekStart, g.id, reviewed)) }

    fun close(week: PayrollWeek) = act("Semana cerrada; se guardó la fotografía de las cifras.") {
        api.close(CloseWeek(week.review.weekStart, week.groups().map { it.id }, week.snapshot()))
    }

    fun reopen(week: PayrollWeek) = act("Semana reabierta.") { api.reopen(week.review.weekStart) }

    fun shareCsv() {
        val week = lastWeek ?: return shareFailed("La pre-nómina aún no ha cargado.")
        val days = week.report.range.days
        _share.value = PayrollShare(_share.value.seq + 1, SharePayload("Pre-nómina ${days.firstOrNull()} al ${days.lastOrNull()}", payrollCsv(week.report)))
    }

    fun shareSummary() {
        val week = lastWeek ?: return shareFailed("La pre-nómina aún no ha cargado.")
        val days = week.report.range.days
        _share.value = PayrollShare(_share.value.seq + 1, SharePayload("Pre-nómina ${days.firstOrNull()} al ${days.lastOrNull()}", payrollSummaryText(week.report, week.review)))
    }

    fun clearShare() {
        _share.value = PayrollShare(_share.value.seq)
    }

    fun shareFailed(message: String) {
        _share.value = PayrollShare(_share.value.seq + 1, error = message)
    }
}

@Composable
fun ColumnScope.PayrollContent(me: Me, vm: PayrollViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val share by vm.share.collectAsState()
    val sharer = rememberSharer()
    var tab by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(share.seq) {
        val payload = share.payload ?: return@LaunchedEffect
        if (!sharer.share(payload)) vm.shareFailed("Este equipo no tiene una app para compartir.") else vm.clearShare()
    }
    share.error?.let { Notice(it) }
    PillTabs(listOf("Semana", "Historial de cierres"), tab, { tab = it })
    if (tab == 1) {
        ClosuresList(me)
        return
    }
    val canReview = me.can("payroll.review")
    val canClose = me.can("payroll.close")
    Row(verticalAlignment = Alignment.CenterVertically) {
        LinkButton("‹ Anterior", { vm.shift(-1) })
        Text("Semana del ${vm.date}", Modifier.weight(1f), color = Brand.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        LinkButton("Siguiente ›", { vm.shift(1) })
    }
    ListFrame(state) { week ->
        var confirm by rememberSaveable { mutableStateOf<String?>(null) }
        val s = week.report.summary
        val days = week.report.range.days
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Pre-nómina · ${days.firstOrNull().orEmpty()} al ${days.lastOrNull().orEmpty()}")
            if (week.review.closed) Notice("Semana cerrada el ${week.review.closure?.closedAt?.take(10)} por ${week.review.closure?.closedBy?.name ?: "—"}.", error = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("Personas", "${s.people}", Modifier.weight(1f))
                Kpi("Trabajado", formatMinutes(s.workedMin), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("Extra aprobado", formatMinutes(s.approvedExtraMin), Modifier.weight(1f), accent = Brand.MintInk, tint = Brand.MintSoft)
                Kpi("Extra pendiente", formatMinutes(s.pendingExtraMin), Modifier.weight(1f), accent = Brand.AmberInk, tint = Brand.AmberSoft)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("Faltas", "${s.absences}", Modifier.weight(1f), accent = Brand.Rose)
                Kpi("Costo semanal", money(s.weeklySalaryCost), Modifier.weight(1.4f))
            }
            InfoRow("Revisados", "${week.groups().count { it.reviewed }} de ${week.groups().size} departamentos")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LinkButton("Compartir CSV", vm::shareCsv)
                LinkButton("Compartir resumen", vm::shareSummary)
            }
        }
        val groups = week.groups()
        groups.forEach { g ->
            BentoCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(g.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (canReview && !week.review.closed) {
                        Text(if (g.reviewed) "Revisado" else "Revisar", color = if (g.reviewed) Brand.MintInk else Brand.Muted, fontSize = 13.sp)
                        Switch(g.reviewed, { vm.review(week, g, it) }, colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk))
                    } else if (g.reviewed) {
                        Text("Revisado", color = Brand.MintInk, fontSize = 13.sp)
                    }
                }
                val cost = g.rows.sumOf { (it.payrollPosition?.dailySalary ?: 0.0) * 7 }
                InfoRow("Costo de la plantilla (7 días)", money(cost))
                g.rows.forEach { r ->
                    val t = r.totals
                    ListRow(
                        title = r.name,
                        detail = "Trabajó ${formatMinutes(t.workedMin)} de ${formatMinutes(t.scheduledMin)} · extra ${formatMinutes(t.approvedExtraMin)} aprobado${if (t.pendingExtraMin > 0) " + ${formatMinutes(t.pendingExtraMin)} por aprobar" else ""}${if (t.absences > 0) " · ${t.absences} falta${if (t.absences > 1) "s" else ""}" else ""}${r.payrollPosition?.let { "\n${it.name} · ${money(it.dailySalary)}/día" } ?: "\nSin puesto de nómina"}",
                        status = if (t.absences > 0) "Faltas" else null,
                        statusColor = Brand.Rose,
                        statusTint = Brand.RoseSoft,
                        leading = { Avatar(r.name, 28) },
                    )
                }
            }
        }
        if (canClose) {
            BentoCard(Modifier.fillMaxWidth()) {
                if (week.review.closed) {
                    Eyebrow("Reabrir")
                    Text("Reabrir deja registro y permite corregir; el cierre anterior queda en el historial.", color = Brand.Muted, fontSize = 13.sp)
                    PrimaryButton("Reabrir la semana", { confirm = "reopen" }, busy = state.busy)
                } else {
                    val pending = groups.count { !it.reviewed }
                    Eyebrow("Cerrar la semana")
                    Text(
                        if (pending == 0) "Todos los departamentos están revisados. Al cerrar se guarda la fotografía de las cifras."
                        else "Faltan $pending departamento${if (pending == 1) "" else "s"} por revisar.",
                        color = Brand.Muted,
                        fontSize = 13.sp,
                    )
                    PrimaryButton("Cerrar semana", { confirm = "close" }, enabled = pending == 0, busy = state.busy)
                }
            }
        }
        confirm?.let { action ->
            AlertDialog(
                onDismissRequest = { confirm = null },
                title = { Text(if (action == "close") "Cerrar la semana" else "Reabrir la semana") },
                text = {
                    Text(
                        if (action == "close")
                            "Se guardará la fotografía de las cifras de la semana del ${days.firstOrNull().orEmpty()} al ${days.lastOrNull().orEmpty()}. Para corregirla después habrá que reabrirla."
                        else "Reabrir deja registro y permite corregir; el cierre anterior queda en el historial.",
                    )
                },
                confirmButton = {
                    LinkButton(if (action == "close") "Cerrar semana" else "Reabrir semana", {
                        if (action == "close") vm.close(week) else vm.reopen(week)
                        confirm = null
                    })
                },
                dismissButton = { LinkButton("Cancelar", { confirm = null }) },
            )
        }
    }
}

class ClosuresViewModel(private val api: PayrollApi) : ListViewModel<List<Closure>>() {
    private val _share = kotlinx.coroutines.flow.MutableStateFlow(PayrollShare())
    val share: kotlinx.coroutines.flow.StateFlow<PayrollShare> = _share

    override suspend fun fetch() = api.closures()

    fun reopen(weekStart: String) = act("Semana reabierta.") { api.reopen(weekStart) }

    fun shareCsv(closure: Closure) {
        _share.value = PayrollShare(_share.value.seq + 1, SharePayload("Cierre de la semana del ${closure.weekStart}", closureCsv(closure)))
    }

    fun shareSummary(closure: Closure) {
        val people = (closure.snapshot?.get("people") as? JsonArray)?.size ?: closure.reviews.size
        _share.value = PayrollShare(
            _share.value.seq + 1,
            SharePayload(
                "Cierre de la semana del ${closure.weekStart}",
                buildString {
                    appendLine("Pre-nómina · semana del ${closure.weekStart}")
                    appendLine("Estado: ${if (closure.closed) "Cerrada" else "Reabierta"}")
                    appendLine("Cerrada el ${closure.closedAt?.take(10).orEmpty()} por ${closure.closedBy?.name ?: "—"}")
                    if (closure.reopenedAt != null) appendLine("Reabierta el ${closure.reopenedAt.take(10)} por ${closure.reopenedBy?.name ?: "—"}")
                    appendLine("Personas en la fotografía: $people")
                    appendLine("Departamentos revisados: ${closure.reviews.size}")
                }.trimEnd(),
            ),
        )
    }

    fun clearShare() {
        _share.value = PayrollShare(_share.value.seq)
    }

    fun shareFailed(message: String) {
        _share.value = PayrollShare(_share.value.seq + 1, error = message)
    }
}

@Composable
private fun ColumnScope.ClosuresList(me: Me, vm: ClosuresViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val share by vm.share.collectAsState()
    val sharer = rememberSharer()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var reopen by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(share.seq) {
        val payload = share.payload ?: return@LaunchedEffect
        if (!sharer.share(payload)) vm.shareFailed("Este equipo no tiene una app para compartir.") else vm.clearShare()
    }
    share.error?.let { Notice(it) }
    ListFrame(state) { list ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Cierres")
            if (list.isEmpty()) Text("Aún no hay semanas cerradas.", color = Brand.Muted)
            list.forEach { c ->
                val expanded = open == c.weekStart
                ListRow(
                    title = "Semana del ${c.weekStart}",
                    detail = buildString {
                        append("Cerrada ${c.closedAt?.take(10).orEmpty()} por ${c.closedBy?.name ?: "—"}")
                        if (c.reopenedAt != null) append("\nReabierta ${c.reopenedAt.take(10)} por ${c.reopenedBy?.name ?: "—"}")
                        append("\n${c.reviews.size} departamento${if (c.reviews.size == 1) "" else "s"} revisado${if (c.reviews.size == 1) "" else "s"}")
                    },
                    status = if (c.closed) "Cerrada" else "Reabierta",
                    statusColor = if (c.closed) Brand.MintInk else Brand.AmberInk,
                    statusTint = if (c.closed) Brand.MintSoft else Brand.AmberSoft,
                    onClick = { open = if (expanded) null else c.weekStart },
                )
                if (expanded) ClosureDetail(c, canReopen = me.can("payroll.close"), onReopen = { reopen = c.weekStart }, onCsv = { vm.shareCsv(c) }, onSummary = { vm.shareSummary(c) })
            }
        }
        reopen?.let { weekStart ->
            AlertDialog(
                onDismissRequest = { reopen = null },
                title = { Text("Reabrir la semana") },
                text = { Text("Se reabrirá la semana del $weekStart y quedará registro en el historial. Podrás volver a revisarla y cerrarla.") },
                confirmButton = { LinkButton("Reabrir semana", { vm.reopen(weekStart); reopen = null }) },
                dismissButton = { LinkButton("Cancelar", { reopen = null }) },
            )
        }
    }
}

@Composable
private fun ClosureDetail(closure: Closure, canReopen: Boolean, onReopen: () -> Unit, onCsv: () -> Unit, onSummary: () -> Unit) {
    val summary = closure.snapshot?.get("summary") as? JsonObject
    val departments = (closure.snapshot?.get("departments") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    val reviews = if (closure.reviews.isNotEmpty()) closure.reviews else ((closure.snapshot?.get("reviews") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty().map {
        ReviewEntry(
            departmentId = (it["departmentId"] as? JsonPrimitive)?.contentOrNull,
            departmentName = (it["departmentName"] as? JsonPrimitive)?.contentOrNull,
            bulk = (it["bulk"] as? JsonPrimitive)?.contentOrNull == "true",
            reviewedAt = (it["reviewedAt"] as? JsonPrimitive)?.contentOrNull,
            reviewedBy = (it["reviewedBy"] as? JsonObject)?.let { by ->
                Named((by["id"] as? JsonPrimitive)?.contentOrNull.orEmpty(), (by["name"] as? JsonPrimitive)?.contentOrNull.orEmpty())
            },
        )
    })
    if (summary != null) {
        val int = { key: String -> (summary[key] as? JsonPrimitive)?.intOrNull ?: 0 }
        InfoRow("Personas", "${int("people")}")
        InfoRow("Trabajado", formatMinutes(int("workedMin")))
        InfoRow("Extra", formatMinutes(int("extraMin")))
        InfoRow("Extra aprobado", formatMinutes(int("approvedExtraMin")))
        InfoRow("Faltas", "${int("absences")}")
        InfoRow("Costo semanal", money((summary["weeklySalaryCost"] as? JsonPrimitive)?.doubleOrNull ?: 0.0))
    }
    departments.forEach { d ->
        val name = (d["name"] as? JsonPrimitive)?.contentOrNull ?: "Sin departamento"
        InfoRow(
            name,
            "${(d["people"] as? JsonPrimitive)?.intOrNull ?: 0} personas · ${formatMinutes((d["normalMin"] as? JsonPrimitive)?.intOrNull ?: 0)} normales · extra ${formatMinutes((d["extraMin"] as? JsonPrimitive)?.intOrNull ?: 0)} · faltas ${(d["absences"] as? JsonPrimitive)?.intOrNull ?: 0}",
        )
    }
    reviews.forEach { r ->
        InfoRow(
            r.departmentName ?: "Sin departamento",
            "Revisado${if (r.bulk) " (todo)" else ""}${r.reviewedAt?.let { " el ${it.take(10)}" } ?: ""}${r.reviewedBy?.let { " por ${it.name}" } ?: ""}",
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LinkButton("Compartir CSV", onCsv)
        LinkButton("Compartir resumen", onSummary)
        if (canReopen && closure.closed) LinkButton("Reabrir", onReopen)
    }
}

// ── Puestos de nómina ─────────────────────────────────────────────────────

class PositionsViewModel(private val api: PayrollApi) : ListViewModel<List<PayrollPosition>>() {
    override suspend fun fetch() = api.positions()
    fun create(name: String, job: String, salary: Double, sbc: Double?) =
        act("Puesto creado.") { api.createPosition(PositionInput(name.trim(), job.ifBlank { null }, salary, sbc)) }
    fun update(p: PayrollPosition, name: String, job: String, salary: Double, sbc: Double?) =
        act("Puesto actualizado.") { api.updatePosition(p.id, PositionEdit(name.trim(), job.ifBlank { null }, salary, sbc)) }
    fun toggle(p: PayrollPosition) = act(if (p.active) "Puesto desactivado; su personal quedó sin puesto." else "Puesto activado.") { api.setPositionActive(p.id, !p.active) }
}

@Composable
fun ColumnScope.PositionsContent(me: Me, vm: PositionsViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }
    val canManage = me.can("payroll.close")
    PillTabs(listOf("Puestos", "Asignar personal", "Configuración"), tab, { tab = it })
    when (tab) {
        1 -> AssignPositionsContent(canManage)
        2 -> PayrollSettingsContent(canManage)
        else -> PositionsList(vm, state, canManage)
    }
}

@Composable
private fun ColumnScope.PositionsList(vm: PositionsViewModel, state: ListState<List<PayrollPosition>>, canManage: Boolean) {
    var name by rememberSaveable { mutableStateOf("") }
    var job by rememberSaveable { mutableStateOf("") }
    var salary by rememberSaveable { mutableStateOf("") }
    var sbc by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.load() }
    ListFrame(state) { list ->
        list.sortedByDescending { it.active }.forEach { p ->
            BentoCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (p.active) Brand.Ink else Brand.Muted)
                    }
                    Text(money(p.dailySalary) + "/día", fontWeight = FontWeight.Bold)
                }
                InfoRow("Puesto", p.jobTitle ?: "—")
                p.sbcDaily?.let { InfoRow("SBC diario", money(it)) }
                InfoRow("Personas", "${p.employees.size}")
                if (canManage) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinkButton(if (p.active) "Desactivar" else "Activar", { vm.toggle(p) })
                        LinkButton("Editar", { editing = if (editing == p.id) null else p.id })
                    }
                    if (p.active) Text("Al desactivar, su personal queda sin puesto de nómina.", color = Brand.Muted, fontSize = 12.sp)
                    if (editing == p.id) {
                        var eName by rememberSaveable(p.id) { mutableStateOf(p.name) }
                        var eJob by rememberSaveable(p.id) { mutableStateOf(p.jobTitle.orEmpty()) }
                        var eSalary by rememberSaveable(p.id) { mutableStateOf(p.dailySalary.toString()) }
                        var eSbc by rememberSaveable(p.id) { mutableStateOf(p.sbcDaily?.toString().orEmpty()) }
                        Field(eName, { eName = it }, "Nombre del puesto")
                        Field(eJob, { eJob = it }, "Cargo (opcional)")
                        Field(eSalary, { eSalary = it.filter { c -> c.isDigit() || c == '.' } }, "Salario diario")
                        Field(eSbc, { eSbc = it.filter { c -> c.isDigit() || c == '.' } }, "SBC diario (opcional)")
                        PrimaryButton(
                            "Guardar cambios",
                            { eSalary.toDoubleOrNull()?.let { vm.update(p, eName, eJob, it, eSbc.toDoubleOrNull()); editing = null } },
                            enabled = eName.trim().length >= 2 && (eSalary.toDoubleOrNull() ?: 0.0) > 0,
                            busy = state.busy,
                        )
                    }
                }
            }
        }
        if (canManage) {
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Nuevo puesto")
                Field(name, { name = it }, "Nombre del puesto")
                Field(job, { job = it }, "Cargo (opcional)")
                Field(salary, { salary = it.filter { c -> c.isDigit() || c == '.' } }, "Salario diario")
                Field(sbc, { sbc = it.filter { c -> c.isDigit() || c == '.' } }, "SBC diario (opcional)")
                PrimaryButton(
                    "Crear puesto",
                    { salary.toDoubleOrNull()?.let { vm.create(name, job, it, sbc.toDoubleOrNull()); name = ""; job = ""; salary = ""; sbc = "" } },
                    enabled = name.trim().length >= 2 && (salary.toDoubleOrNull() ?: 0.0) > 0,
                    busy = state.busy,
                )
            }
        }
    }
}
