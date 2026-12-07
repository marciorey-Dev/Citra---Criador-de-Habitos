package com.example.data.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID

enum class FinanceEntryType(val id: String, val label: String) {
    EXPENSE("EXPENSE", "Despesa"),
    INCOME("INCOME", "Renda");

    companion object {
        fun fromId(id: String): FinanceEntryType =
            entries.find { it.id == id } ?: EXPENSE
    }
}

enum class FinancePriority(val id: String, val label: String) {
    MANDATORY("MANDATORY", "Obrigatória"),
    OPTIONAL("OPTIONAL", "Opcional");

    companion object {
        fun fromId(id: String): FinancePriority =
            entries.find { it.id == id } ?: MANDATORY
    }
}

enum class FinanceCurrency(
    val code: String,
    val symbol: String,
    val displayName: String,
    val countryOrOrigin: String = ""
) {
    // Principais e PALOP
    AOA("AOA", "Kz", "Kwanza Angolano (Kz)", "Angola"),
    MZN("MZN", "MT", "Metical Moçambicano (MT)", "Moçambique, Mozambique"),
    BRL("BRL", "R$", "Real Brasileiro (R$)", "Brasil, Brazil"),
    EUR("EUR", "€", "Euro (€)", "União Europeia, Portugal, Espanha, França, Alemanha, Itália"),
    USD("USD", "$", "Dólar Americano ($)", "Estados Unidos, EUA, USA"),
    GBP("GBP", "£", "Libra Esterlina (£)", "Reino Unido, Inglaterra, Great Britain, UK"),
    CVE("CVE", "Esc", "Escudo Cabo-verdiano (Esc)", "Cabo Verde"),
    STN("STN", "Db", "Dobra São-tomense (Db)", "São Tomé e Príncipe"),

    // América
    CAD("CAD", "C$", "Dólar Canadense (C$)", "Canadá, Canada"),
    MXN("MXN", "Mex$", "Peso Mexicano (Mex$)", "México, Mexico"),
    ARS("ARS", "ARS$", "Peso Argentino (ARS$)", "Argentina"),
    CLP("CLP", "CLP$", "Peso Chileno (CLP$)", "Chile"),
    COP("COP", "COL$", "Peso Colombiano (COL$)", "Colômbia, Colombia"),
    PEN("PEN", "S/", "Sol Peruano (S/)", "Peru"),
    UYU("UYU", "\$U", "Peso Uruguaio (\$U)", "Uruguai, Uruguay"),

    // Europa
    CHF("CHF", "CHF", "Franco Suíço (CHF)", "Suíça, Switzerland"),
    SEK("SEK", "kr", "Coroa Sueca (kr)", "Suécia, Sweden"),
    NOK("NOK", "kr", "Coroa Norueguesa (kr)", "Noruega, Norway"),
    DKK("DKK", "kr", "Coroa Dinamarquesa (kr)", "Dinamarca, Denmark"),
    PLN("PLN", "zł", "Złoty Polonês (zł)", "Polônia, Poland"),
    RUB("RUB", "₽", "Rublo Russo (₽)", "Rússia, Russia"),
    TRY("TRY", "₺", "Lira Turca (₺)", "Turquia, Turkey"),

    // África
    ZAR("ZAR", "R", "Rand Sul-Africano (R)", "África do Sul, South Africa"),
    NGN("NGN", "₦", "Naira Nigeriana (₦)", "Nigéria, Nigeria"),
    GHS("GHS", "GH₵", "Cedi Ganês (GH₵)", "Gana, Ghana"),
    KES("KES", "KSh", "Xelim Queniano (KSh)", "Quênia, Kenya"),
    EGP("EGP", "E£", "Libra Egípcia (E£)", "Egito, Egypt"),
    MAD("MAD", "DH", "Dirham Marroquino (DH)", "Marrocos, Morocco"),

    // Ásia e Oceania
    JPY("JPY", "¥", "Iene Japonês (¥)", "Japão, Japan"),
    CNY("CNY", "¥", "Yuan Chinês (¥)", "China"),
    INR("INR", "₹", "Rúpia Indiana (₹)", "Índia, India"),
    KRW("KRW", "₩", "Won Sul-Coreano (₩)", "Coreia do Sul, South Korea"),
    SGD("SGD", "S$", "Dólar de Singapura (S$)", "Singapura, Singapore"),
    HKD("HKD", "HK$", "Dólar de Hong Kong (HK$)", "Hong Kong"),
    AUD("AUD", "A$", "Dólar Australiano (A$)", "Austrália, Australia"),
    NZD("NZD", "NZ$", "Dólar Neozelandês (NZ$)", "Nova Zelândia, New Zealand"),
    AED("AED", "AED", "Dirham dos EAU (AED)", "Emirados Árabes Unidos, UAE, Dubai"),
    SAR("SAR", "SAR", "Rial Saudita (SAR)", "Arábia Saudita, Saudi Arabia"),
    QAR("QAR", "QAR", "Rial Catari (QAR)", "Catar, Qatar"),
    ILS("ILS", "₪", "Novo Shekel Israelense (₪)", "Israel"),
    THB("THB", "฿", "Baht Tailandês (฿)", "Tailândia, Thailand"),
    IDR("IDR", "Rp", "Rupia Indonésia (Rp)", "Indonésia, Indonesia"),
    MYR("MYR", "RM", "Ringgit Malaio (RM)", "Malásia, Malaysia"),
    PHP("PHP", "₱", "Peso Filipino (₱)", "Filipinas, Philippines"),
    VND("VND", "₫", "Dong Vietnamita (₫)", "Vietnã, Vietnam"),
    TWD("TWD", "NT$", "Novo Dólar Taiwanês (NT$)", "Taiwan"),
    PKR("PKR", "₨", "Rúpia Paquistanesa (₨)", "Paquistão, Pakistan"),
    BDT("BDT", "৳", "Taka de Bangladesh (৳)", "Bangladesh"),

    // Outros Países / Europa & América Latina
    CZK("CZK", "Kč", "Coroa Checa (Kč)", "Chéquia, República Checa, Czech Republic"),
    HUF("HUF", "Ft", "Florim Húngaro (Ft)", "Hungria, Hungary"),
    RON("RON", "lei", "Leu Romeno (lei)", "Romênia, Romania"),
    BGN("BGN", "лв", "Lev Búlgaro (лв)", "Bulgária, Bulgaria"),
    ISK("ISK", "kr", "Coroa Islandesa (kr)", "Islândia, Iceland"),
    CRC("CRC", "₡", "Colón Costarriquenho (₡)", "Costa Rica"),
    DOP("DOP", "RD$", "Peso Dominicano (RD$)", "República Dominicana"),
    DZD("DZD", "DA", "Dinar Argelino (DA)", "Argélia, Algeria"),
    TND("TND", "DT", "Dinar Tunisiano (DT)", "Tunísia, Tunisia"),
    KWD("KWD", "KD", "Dinar Kuwaitiano (KD)", "Kuwait"),
    BHD("BHD", "BD", "Dinar do Bahrein (BD)", "Bahrein, Bahrain"),
    OMR("OMR", "RO", "Rial de Omã (RO)", "Omã, Oman"),

    // Criptomoedas
    BTC("BTC", "₿", "Bitcoin (BTC)", "Criptomoeda, Global, Decentralized"),
    ETH("ETH", "Ξ", "Ethereum (ETH)", "Criptomoeda, Global, Smart Contracts"),
    USDT("USDT", "₮", "Tether USD (USDT)", "Criptomoeda, Stablecoin, Global"),
    USDC("USDC", "USDC", "USD Coin (USDC)", "Criptomoeda, Stablecoin, Global"),
    SOL("SOL", "SOL", "Solana (SOL)", "Criptomoeda, Global"),
    BNB("BNB", "BNB", "BNB (BNB)", "Criptomoeda, Binance, Global"),
    XRP("XRP", "XRP", "XRP (XRP)", "Criptomoeda, Ripple, Global"),
    ADA("ADA", "ADA", "Cardano (ADA)", "Criptomoeda, Global"),
    DOGE("DOGE", "Ð", "Dogecoin (DOGE)", "Criptomoeda, Global, Meme"),
    DOT("DOT", "DOT", "Polkadot (DOT)", "Criptomoeda, Global"),
    POL("POL", "POL", "Polygon Token (POL/MATIC)", "Criptomoeda, Polygon, Global"),
    AVAX("AVAX", "AVAX", "Avalanche (AVAX)", "Criptomoeda, Global"),
    LINK("LINK", "LINK", "Chainlink (LINK)", "Criptomoeda, Oracle, Global"),
    LTC("LTC", "Ł", "Litecoin (LTC)", "Criptomoeda, Global");

    fun matchesSearch(query: String): Boolean {
        if (query.isBlank()) return true
        fun normalize(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        val q = normalize(query.trim())
        return normalize(code).contains(q) ||
                normalize(symbol).contains(q) ||
                normalize(displayName).contains(q) ||
                normalize(countryOrOrigin).contains(q)
    }

    companion object {
        fun fromCode(code: String): FinanceCurrency =
            entries.find { it.code.equals(code, ignoreCase = true) } ?: AOA
    }
}

@Entity(tableName = "finance_categories")
data class FinanceCategory(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val type: String, // "EXPENSE" or "INCOME"
    val name: String,
    val iconName: String,
    val colorHex: Long,
    val isDefault: Boolean = false,
    val isArchived: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "finance_entries",
    indices = [
        Index("deletedAt"),
        Index("dateMillis"),
        Index("categoryId")
    ]
)
data class FinanceEntry(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val type: String, // "EXPENSE" or "INCOME"
    val name: String,
    val comment: String = "",
    val categoryId: String,
    val walletName: String = "Carteira Principal",
    val currencyCode: String = "AOA",
    val dateMillis: Long = System.currentTimeMillis(),
    val quantity: Double = 1.0,
    val unit: String = "",
    val unitPriceMinor: Long? = null,
    val totalAmountMinor: Long,
    val priority: String = "MANDATORY", // "MANDATORY" or "OPTIONAL"
    val tagsCsv: String = "",
    val attachmentUri: String? = null,
    val isPlanned: Boolean = false,
    val plannedAmountMinor: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    fun isWalletTransfer(): Boolean =
        categoryId == "transfer_out" || categoryId == "transfer_in"
}

enum class FinanceWalletType(val id: String, val label: String) {
    CASH("CASH", "Dinheiro vivo"),
    BANK("BANK", "Conta bancária"),
    MOBILE("MOBILE", "Carteira móvel");

    companion object {
        fun fromId(id: String): FinanceWalletType = entries.find { it.id == id } ?: CASH
    }
}

@Entity(tableName = "finance_wallets")
data class FinanceWallet(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: String = FinanceWalletType.CASH.id,
    val currencyCode: String = "AOA",
    val initialBalanceMinor: Long = 0L,
    val colorHex: Long = 0xFFFF8B1F,
    val isDefault: Boolean = false,
    val isGoalWallet: Boolean = false,
    val goalTargetMinor: Long = 0L,
    val showOnSummaryScreen: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

fun computeWalletBalanceMinor(
    wallet: FinanceWallet,
    entries: List<FinanceEntry>,
    exchangeRates: List<FinanceExchangeRate> = emptyList()
): Long {
    val net = entries
        .filter { !it.isPlanned && it.walletName.equals(wallet.name, ignoreCase = true) }
        .sumOf { entry ->
            val converted = convertFinanceMinorUnits(
                entry.totalAmountMinor,
                entry.currencyCode,
                wallet.currencyCode,
                exchangeRates
            )
            if (entry.type == FinanceEntryType.INCOME.id) converted else -converted
        }
    return wallet.initialBalanceMinor + net
}

@Entity(tableName = "finance_exchange_rates")
data class FinanceExchangeRate(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val fromCurrency: String,
    val toCurrency: String,
    val rate: Double,
    val recordedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "finance_budgets")
data class FinanceBudget(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val categoryId: String,
    val name: String = "",
    val walletName: String = "",
    val limitMinor: Long,
    val currencyCode: String = "AOA",
    val alert80SentMonth: String = "",
    val alert100SentMonth: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "finance_recurring_rules")
data class FinanceRecurringRule(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val type: String = FinanceEntryType.EXPENSE.id,
    val name: String,
    val categoryId: String,
    val walletName: String = "Carteira Principal",
    val currencyCode: String = "AOA",
    val amountMinor: Long,
    val priority: String = FinancePriority.MANDATORY.id,
    val frequency: String = FinanceLinkFrequency.MONTHLY.id,
    val reminderDaysBefore: Int = 1,
    val nextDueMillis: Long = System.currentTimeMillis(),
    val lastRemindedDueMillis: Long = 0L,
    val isActive: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

fun convertFinanceMinorUnits(
    amountMinor: Long,
    fromCurrency: String,
    toCurrency: String,
    rates: List<FinanceExchangeRate>
): Long {
    if (fromCurrency.equals(toCurrency, ignoreCase = true) || amountMinor == 0L) return amountMinor
    val direct = rates
        .filter { it.fromCurrency.equals(fromCurrency, ignoreCase = true) && it.toCurrency.equals(toCurrency, ignoreCase = true) }
        .maxByOrNull { it.recordedAt }
    if (direct != null && direct.rate > 0.0) {
        return kotlin.math.round(amountMinor * direct.rate).toLong()
    }
    val inverse = rates
        .filter { it.fromCurrency.equals(toCurrency, ignoreCase = true) && it.toCurrency.equals(fromCurrency, ignoreCase = true) }
        .maxByOrNull { it.recordedAt }
    if (inverse != null && inverse.rate > 0.0) {
        return kotlin.math.round(amountMinor / inverse.rate).toLong()
    }
    return amountMinor
}

enum class FinanceLinkSource(val id: String, val label: String) {
    EXPENSE("EXPENSE", "Despesas"),
    INCOME("INCOME", "Rendas"),
    BOTH("BOTH", "Ambas");

    companion object {
        fun fromId(id: String): FinanceLinkSource = entries.find { it.id == id } ?: BOTH
    }
}

enum class FinanceLinkFrequency(val id: String, val label: String) {
    DAILY("DAILY", "Diária"),
    WEEKLY("WEEKLY", "Semanal"),
    MONTHLY("MONTHLY", "Mensal"),
    ANNUAL("ANNUAL", "Anual"),
    MANUAL("MANUAL", "Manual");

    companion object {
        fun fromId(id: String): FinanceLinkFrequency = entries.find { it.id == id } ?: MONTHLY
    }
}

enum class FinanceLinkWriteMode(val id: String, val label: String) {
    REPLACE_BLOCK("REPLACE_BLOCK", "Substituir o bloco"),
    APPEND_SECTION("APPEND_SECTION", "Acrescentar nova secção por período"),
    NEW_NOTE_PER_PERIOD("NEW_NOTE_PER_PERIOD", "Criar nota nova por período");

    companion object {
        fun fromId(id: String): FinanceLinkWriteMode = entries.find { it.id == id } ?: REPLACE_BLOCK
    }
}

enum class FinanceLinkGroupBy(val id: String, val label: String) {
    PRIORITY("PRIORITY", "Prioridade"),
    CATEGORY("CATEGORY", "Categoria"),
    NONE("NONE", "Sem grupos");

    companion object {
        fun fromId(id: String): FinanceLinkGroupBy = entries.find { it.id == id } ?: PRIORITY
    }
}

enum class FinanceNoteTemplate(
    val id: String,
    val title: String,
    val description: String,
    val defaultSource: FinanceLinkSource,
    val defaultFrequency: FinanceLinkFrequency,
    val defaultGroupBy: FinanceLinkGroupBy,
    val defaultAutoSummary: Boolean
) {
    MONTHLY_EXPENSES(
        id = "MONTHLY_EXPENSES",
        title = "Despesas Mensais",
        description = "Obrigatórias, opcionais, saldo final e simulação",
        defaultSource = FinanceLinkSource.EXPENSE,
        defaultFrequency = FinanceLinkFrequency.MONTHLY,
        defaultGroupBy = FinanceLinkGroupBy.PRIORITY,
        defaultAutoSummary = false
    ),
    MONTHLY_INCOME(
        id = "MONTHLY_INCOME",
        title = "Rendas do Mês",
        description = "Tabela de rendas por categoria e total",
        defaultSource = FinanceLinkSource.INCOME,
        defaultFrequency = FinanceLinkFrequency.MONTHLY,
        defaultGroupBy = FinanceLinkGroupBy.CATEGORY,
        defaultAutoSummary = false
    ),
    FULL_BALANCE(
        id = "FULL_BALANCE",
        title = "Balanço Completo",
        description = "Rendas, despesas, saldo e resumo automático",
        defaultSource = FinanceLinkSource.BOTH,
        defaultFrequency = FinanceLinkFrequency.MONTHLY,
        defaultGroupBy = FinanceLinkGroupBy.PRIORITY,
        defaultAutoSummary = true
    ),
    SHOPPING_LIST(
        id = "SHOPPING_LIST",
        title = "Lista de Compras",
        description = "Itens com preço previsto, ligados ao planeado vs. real",
        defaultSource = FinanceLinkSource.EXPENSE,
        defaultFrequency = FinanceLinkFrequency.WEEKLY,
        defaultGroupBy = FinanceLinkGroupBy.NONE,
        defaultAutoSummary = false
    ),
    WEEKLY_REPORT(
        id = "WEEKLY_REPORT",
        title = "Relatório Semanal",
        description = "Resumo dos últimos 7 dias",
        defaultSource = FinanceLinkSource.BOTH,
        defaultFrequency = FinanceLinkFrequency.WEEKLY,
        defaultGroupBy = FinanceLinkGroupBy.CATEGORY,
        defaultAutoSummary = true
    ),
    ANNUAL_REPORT(
        id = "ANNUAL_REPORT",
        title = "Relatório Anual",
        description = "Soma consolidada do ano",
        defaultSource = FinanceLinkSource.BOTH,
        defaultFrequency = FinanceLinkFrequency.ANNUAL,
        defaultGroupBy = FinanceLinkGroupBy.CATEGORY,
        defaultAutoSummary = true
    )
}

@Entity(tableName = "finance_note_links")
data class FinanceNoteLink(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val noteId: Long,
    val noteUuid: String,
    val blockId: String,
    val sourceType: String = FinanceLinkSource.BOTH.id,
    val frequency: String = FinanceLinkFrequency.MONTHLY.id,
    val scheduleHour: Int = 23,
    val scheduleMinute: Int = 59,
    val writeMode: String = FinanceLinkWriteMode.REPLACE_BLOCK.id,
    val newNoteTitleTemplate: String = "Despesas Mensais · {mês} {ano}",
    val groupBy: String = FinanceLinkGroupBy.PRIORITY.id,
    val mergeSameItems: Boolean = false,
    val extraColumnsCsv: String = "", // "CATEGORY,DATE,COMMENT"
    val includeBalanceSummary: Boolean = true,
    val includeAutoSummary: Boolean = false,
    val includeMermaidChart: Boolean = false,
    val filterCategoriesCsv: String = "",
    val filterPriority: String = "",
    val filterWallet: String = "",
    val filterTagsCsv: String = "",
    val filterCurrency: String = "",
    val notifyOnUpdate: Boolean = false,
    val emptyPeriodBehavior: String = "WRITE_EMPTY", // "WRITE_EMPTY" or "DO_NOTHING"
    val status: String = "ACTIVE", // "ACTIVE" or "PAUSED"
    val lastExecutedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "finance_link_executions")
data class FinanceLinkExecution(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val linkId: String,
    val executedAt: Long = System.currentTimeMillis(),
    val entriesCount: Int = 0,
    val resultStatus: String = "SUCCESS",
    val previousNoteContent: String? = null
)

fun formatFinanceAmount(
    amountMinor: Long,
    currency: FinanceCurrency,
    hideValues: Boolean = false
): String {
    if (hideValues) {
        return "•••• ${currency.symbol}"
    }
    val isNegative = amountMinor < 0
    val absMinor = kotlin.math.abs(amountMinor)
    val whole = absMinor / 100
    val cents = (absMinor % 100).toInt()
    val numberFormat = NumberFormat.getIntegerInstance(Locale("pt", "AO"))
    val wholeFormatted = numberFormat.format(whole)
    val sign = if (isNegative) "−" else ""
    return if (cents == 0) {
        "$sign$wholeFormatted ${currency.symbol}"
    } else {
        val centsStr = cents.toString().padStart(2, '0')
        "$sign$wholeFormatted,$centsStr ${currency.symbol}"
    }
}

fun parseDecimalToMinorUnits(input: String): Long? {
    val cleaned = input.trim()
        .replace("\u00A0", "")
        .replace(" ", "")
        .replace(Regex("[^0-9,.-]"), "")
    if (cleaned.isEmpty() || cleaned == "-" || cleaned == "." || cleaned == ",") return null

    val isNegative = cleaned.startsWith("-")
    val unsigned = cleaned.removePrefix("-").removePrefix("+")
    if (unsigned.isEmpty()) return null

    val lastDot = unsigned.lastIndexOf('.')
    val lastComma = unsigned.lastIndexOf(',')
    val dotCount = unsigned.count { it == '.' }
    val commaCount = unsigned.count { it == ',' }

    val normalized = when {
        lastDot >= 0 && lastComma >= 0 -> {
            // Both '.' and ',' present -> whichever appears last is decimal, earlier ones are thousand grouping
            if (lastComma > lastDot) {
                unsigned.replace(".", "").replace(",", ".")
            } else {
                unsigned.replace(",", "")
            }
        }
        commaCount > 1 -> {
            val parts = unsigned.split(",")
            val tail = parts.last()
            if (tail.length <= 2) {
                parts.dropLast(1).joinToString("") + "." + tail
            } else {
                unsigned.replace(",", "")
            }
        }
        dotCount > 1 -> {
            val parts = unsigned.split(".")
            val tail = parts.last()
            if (tail.length <= 2) {
                parts.dropLast(1).joinToString("") + "." + tail
            } else {
                unsigned.replace(".", "")
            }
        }
        lastComma >= 0 -> unsigned.replace(",", ".")
        else -> unsigned
    }

    val value = normalized.toDoubleOrNull() ?: return null
    val absMinor = kotlin.math.round(value * 100.0).toLong()
    return if (isNegative) -absMinor else absMinor
}

fun localMillisToDatePickerUtcMillis(localMillis: Long): Long {
    val localCal = java.util.Calendar.getInstance().apply { timeInMillis = localMillis }
    val utcCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            localCal.get(java.util.Calendar.YEAR),
            localCal.get(java.util.Calendar.MONTH),
            localCal.get(java.util.Calendar.DAY_OF_MONTH),
            0, 0, 0
        )
    }
    return utcCal.timeInMillis
}

fun datePickerUtcMillisToLocalMillis(utcMillis: Long, preserveTimeFromLocalMillis: Long = System.currentTimeMillis()): Long {
    val utcCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    val timeCal = java.util.Calendar.getInstance().apply { timeInMillis = preserveTimeFromLocalMillis }
    val localCal = java.util.Calendar.getInstance().apply {
        clear()
        set(
            utcCal.get(java.util.Calendar.YEAR),
            utcCal.get(java.util.Calendar.MONTH),
            utcCal.get(java.util.Calendar.DAY_OF_MONTH),
            timeCal.get(java.util.Calendar.HOUR_OF_DAY),
            timeCal.get(java.util.Calendar.MINUTE),
            timeCal.get(java.util.Calendar.SECOND)
        )
        set(java.util.Calendar.MILLISECOND, 0)
    }
    return localCal.timeInMillis
}

fun isSameLocalDayMillis(aMillis: Long, bMillis: Long): Boolean {
    val calA = java.util.Calendar.getInstance().apply { timeInMillis = aMillis }
    val calB = java.util.Calendar.getInstance().apply { timeInMillis = bMillis }
    return calA.get(java.util.Calendar.YEAR) == calB.get(java.util.Calendar.YEAR) &&
        calA.get(java.util.Calendar.DAY_OF_YEAR) == calB.get(java.util.Calendar.DAY_OF_YEAR)
}

fun resolveAnchoredEntryDateMillis(
    anchorMillis: Long,
    nowMillis: Long = System.currentTimeMillis()
): Long {
    if (isSameLocalDayMillis(anchorMillis, nowMillis)) return nowMillis
    val anchorCal = java.util.Calendar.getInstance().apply { timeInMillis = anchorMillis }
    val nowCal = java.util.Calendar.getInstance().apply { timeInMillis = nowMillis }
    anchorCal.set(java.util.Calendar.HOUR_OF_DAY, nowCal.get(java.util.Calendar.HOUR_OF_DAY))
    anchorCal.set(java.util.Calendar.MINUTE, nowCal.get(java.util.Calendar.MINUTE))
    anchorCal.set(java.util.Calendar.SECOND, nowCal.get(java.util.Calendar.SECOND))
    anchorCal.set(java.util.Calendar.MILLISECOND, 0)
    return anchorCal.timeInMillis
}

fun formatMinorUnitsForInput(amountMinor: Long): String {
    val whole = amountMinor / 100
    val cents = kotlin.math.abs((amountMinor % 100).toInt())
    return if (cents == 0) {
        whole.toString()
    } else {
        "$whole,${cents.toString().padStart(2, '0')}"
    }
}

object FinanceCategoryIcons {
    val availableIcons: List<Pair<String, ImageVector>> = listOf(
        "shopping_cart" to Icons.Default.ShoppingCart,
        "directions_bus" to Icons.Default.DirectionsBus,
        "home" to Icons.Default.Home,
        "medical_services" to Icons.Default.MedicalServices,
        "school" to Icons.Default.School,
        "sports_esports" to Icons.Default.SportsEsports,
        "work" to Icons.Default.Work,
        "receipt_long" to Icons.Default.ReceiptLong,
        "card_giftcard" to Icons.Default.CardGiftcard,
        "handshake" to Icons.Default.Handshake,
        "trending_up" to Icons.Default.TrendingUp,
        "add_circle" to Icons.Default.AddCircle,
        "restaurant" to Icons.Default.Restaurant,
        "local_cafe" to Icons.Default.LocalCafe,
        "flight" to Icons.Default.Flight,
        "pets" to Icons.Default.Pets,
        "build" to Icons.Default.Build,
        "star" to Icons.Default.Star,
        // Extra 36 icons (total 54 = 3x 18)
        "directions_car" to Icons.Default.DirectionsCar,
        "local_gas_station" to Icons.Default.LocalGasStation,
        "local_grocery_store" to Icons.Default.LocalGroceryStore,
        "shopping_bag" to Icons.Default.ShoppingBag,
        "checkroom" to Icons.Default.Checkroom,
        "fitness_center" to Icons.Default.FitnessCenter,
        "local_pharmacy" to Icons.Default.LocalPharmacy,
        "spa" to Icons.Default.Spa,
        "movie" to Icons.Default.Movie,
        "music_note" to Icons.Default.MusicNote,
        "phone_android" to Icons.Default.PhoneAndroid,
        "wifi" to Icons.Default.Wifi,
        "bolt" to Icons.Default.Bolt,
        "water_drop" to Icons.Default.WaterDrop,
        "cleaning_services" to Icons.Default.CleaningServices,
        "child_care" to Icons.Default.ChildCare,
        "favorite" to Icons.Default.Favorite,
        "celebration" to Icons.Default.Celebration,
        "cake" to Icons.Default.Cake,
        "fastfood" to Icons.Default.Fastfood,
        "local_bar" to Icons.Default.LocalBar,
        "hotel" to Icons.Default.Hotel,
        "beach_access" to Icons.Default.BeachAccess,
        "menu_book" to Icons.Default.MenuBook,
        "computer" to Icons.Default.Computer,
        "camera_alt" to Icons.Default.CameraAlt,
        "brush" to Icons.Default.Brush,
        "account_balance" to Icons.Default.AccountBalance,
        "account_balance_wallet" to Icons.Default.AccountBalanceWallet,
        "savings" to Icons.Default.Savings,
        "credit_card" to Icons.Default.CreditCard,
        "payments" to Icons.Default.Payments,
        "attach_money" to Icons.Default.AttachMoney,
        "store" to Icons.Default.Store,
        "volunteer_activism" to Icons.Default.VolunteerActivism,
        "gavel" to Icons.Default.Gavel
    )

    val availableColors: List<Long> = listOf(
        // Original 10
        0xFFFF8B1F, // Citra Orange
        0xFF3FA34D, // Citra Green
        0xFF2196F3, // Blue
        0xFFE8451F, // Coral Red
        0xFF9C27B0, // Purple
        0xFF009688, // Teal
        0xFFFFB300, // Amber
        0xFF3F51B5, // Indigo
        0xFFE91E63, // Pink
        0xFF607D8B, // Slate
        // Extra 20 (total 30 = 3x 10)
        0xFFD32F2F, // Crimson
        0xFFF44336, // Red
        0xFFFF5722, // Deep Orange
        0xFFFF9800, // Orange
        0xFFFBC02D, // Gold
        0xFFCDDC39, // Lime
        0xFF8BC34A, // Light Green
        0xFF2E7D32, // Forest Green
        0xFF00C853, // Emerald
        0xFF00BCD4, // Cyan
        0xFF03A9F4, // Light Blue
        0xFF1565C0, // Navy Blue
        0xFF673AB7, // Deep Purple
        0xFFAB47BC, // Orchid
        0xFFEC407A, // Rose
        0xFF795548, // Brown
        0xFF8D6E63, // Warm Taupe
        0xFF9E9E9E, // Neutral Gray
        0xFF455A64, // Dark Slate
        0xFF26A69A  // Seafoam
    )

    fun iconForName(name: String): ImageVector =
        availableIcons.find { it.first == name }?.second ?: Icons.Default.Category

    fun defaultCategories(): List<FinanceCategory> = listOf(
        // 6 Default Expense Categories
        FinanceCategory(
            id = "def_exp_food",
            type = FinanceEntryType.EXPENSE.id,
            name = "Alimentação",
            iconName = "shopping_cart",
            colorHex = 0xFFFF8B1F,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_exp_transport",
            type = FinanceEntryType.EXPENSE.id,
            name = "Transporte",
            iconName = "directions_bus",
            colorHex = 0xFF2196F3,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_exp_home",
            type = FinanceEntryType.EXPENSE.id,
            name = "Casa e contas",
            iconName = "home",
            colorHex = 0xFF9C27B0,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_exp_health",
            type = FinanceEntryType.EXPENSE.id,
            name = "Saúde e cuidados",
            iconName = "medical_services",
            colorHex = 0xFFE8451F,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_exp_edu",
            type = FinanceEntryType.EXPENSE.id,
            name = "Educação",
            iconName = "school",
            colorHex = 0xFF3F51B5,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_exp_leisure",
            type = FinanceEntryType.EXPENSE.id,
            name = "Lazer",
            iconName = "sports_esports",
            colorHex = 0xFF009688,
            isDefault = true
        ),
        // 6 Default Income Categories
        FinanceCategory(
            id = "def_inc_salary",
            type = FinanceEntryType.INCOME.id,
            name = "Salário",
            iconName = "work",
            colorHex = 0xFF3FA34D,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_inc_freelance",
            type = FinanceEntryType.INCOME.id,
            name = "Negócio / Freelance",
            iconName = "receipt_long",
            colorHex = 0xFF009688,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_inc_gift",
            type = FinanceEntryType.INCOME.id,
            name = "Presente",
            iconName = "card_giftcard",
            colorHex = 0xFFE91E63,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_inc_debt",
            type = FinanceEntryType.INCOME.id,
            name = "Dívida recebida",
            iconName = "handshake",
            colorHex = 0xFF2196F3,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_inc_invest",
            type = FinanceEntryType.INCOME.id,
            name = "Investimentos",
            iconName = "trending_up",
            colorHex = 0xFFFFB300,
            isDefault = true
        ),
        FinanceCategory(
            id = "def_inc_other",
            type = FinanceEntryType.INCOME.id,
            name = "Outras",
            iconName = "add_circle",
            colorHex = 0xFF607D8B,
            isDefault = true
        )
    )
}
