package com.shieldstream.tv.details

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.shieldstream.tv.ui.component.tvClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.shieldstream.tv.model.CatalogDetails
import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import java.text.NumberFormat
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale

/** Fecha «yyyy-MM-dd» escrita larga en el idioma de la app; si no se entiende, tal cual. */
internal fun formatFactDate(date: String, locale: Locale): String =
    runCatching {
        // java.time pide Android 8 (API 26) y la app llega a Android 5, así que se usa el formato clásico.
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(date)!!
        DateFormat.getDateInstance(DateFormat.LONG, locale).format(parsed)
    }.getOrDefault(date)

/**
 * Cantidad que TMDB da en dólares. Con el cambio del día ([usdToEur]) se enseña en euros, redondeada y con «≈» porque
 * es el cambio de hoy y no el de cuando se estrenó; sin cambio, en dólares.
 */
internal fun formatFactMoney(amount: Long, locale: Locale, usdToEur: Double? = null): String {
    if (usdToEur == null) return NumberFormat.getIntegerInstance(locale).format(amount) + " $"
    val euros = Math.round(amount * usdToEur / 1_000.0) * 1_000L
    return "≈ " + NumberFormat.getIntegerInstance(locale).format(euros) + " €"
}

/**
 * «Datos» al final de la ficha: estreno, país, idiomas, productoras, productores, guion y dinero. Se puede enfocar
 * para que la página baje hasta aquí con el mando.
 */
@Composable
internal fun FactsSection(details: CatalogDetails, onOpenCompany: (Int) -> Unit = {}, enabled: Boolean = true) {
    val facts = details.facts
    val locale = remember { Lang.locale }
    val original = details.originalTitle?.takeIf { it.isNotBlank() && !it.equals(details.item.title, ignoreCase = true) }
    val rows = buildList {
        original?.let { add(localizedStringResource(StringsR.string.details_fact_original_title) to it) }
        facts.releaseDate?.takeIf { it.isNotBlank() }?.let {
            add(localizedStringResource(StringsR.string.details_fact_release) to formatFactDate(it, locale))
        }
        if (facts.countries.isNotEmpty()) add(localizedStringResource(StringsR.string.details_fact_countries) to facts.countries.joinToString(", "))
        if (facts.languages.isNotEmpty()) add(localizedStringResource(StringsR.string.details_fact_languages) to facts.languages.joinToString(", "))
        if (facts.networks.isNotEmpty()) add(localizedStringResource(StringsR.string.details_fact_networks) to facts.networks.joinToString(", "))
        if (facts.producers.isNotEmpty()) add(localizedStringResource(StringsR.string.details_fact_producers) to facts.producers.joinToString(", "))
        if (facts.writers.isNotEmpty()) add(localizedStringResource(StringsR.string.details_fact_writers) to facts.writers.joinToString(", "))
        facts.budget?.let { add(localizedStringResource(StringsR.string.details_fact_budget) to formatFactMoney(it, locale, facts.usdToEur.takeIf { !Lang.isEnglish })) }
        facts.revenue?.let { add(localizedStringResource(StringsR.string.details_fact_revenue) to formatFactMoney(it, locale, facts.usdToEur.takeIf { !Lang.isEnglish })) }
    }
    if (rows.isEmpty() && facts.companies.isEmpty()) return

    var focused by remember { mutableStateOf(false) }
    SectionTitle(localizedStringResource(StringsR.string.details_facts_title))
    if (rows.isNotEmpty()) Column(
        Modifier
            .padding(horizontal = 56.dp)
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .then(if (focused) Modifier.border(2.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(8.dp)) else Modifier)
            .padding(14.dp),
    ) {
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) Spacer(Modifier.height(6.dp))
            Row {
                Text(
                    text = label,
                    color = Grey,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.width(180.dp),
                )
                Text(
                    text = value,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    if (facts.companies.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = localizedStringResource(StringsR.string.details_fact_companies),
            color = Grey,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 70.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 56.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(facts.companies, key = { it.id }) { company ->
                CompanyChip(company.name, enabled) { onOpenCompany(company.id) }
            }
        }
    }
}

/** Productora que se pulsa para ver todo lo que ha hecho, igual que una persona del reparto. */
@Composable
private fun CompanyChip(name: String, enabled: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Text(
        text = name,
        color = if (focused) Color.Black else Color.White,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .tvClickable(enabled = enabled, onClick = onClick)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
            .padding(horizontal = 18.dp, vertical = 9.dp),
    )
}
