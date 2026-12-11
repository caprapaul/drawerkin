package com.paul.launcher

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.net.toUri

/** One entry of the results of the search screen's Search with and Quick results items. */
sealed interface SearchResult {
    /** The calculator's answer, [result], for an arithmetic query (see [calculate]). */
    data class Calculation(val result: String) : SearchResult

    /** A search for the query with [engine], opening [url]. */
    data class WebSearch(val engine: String, val url: String) : SearchResult

    /**
     * A search for [term] on the search target [name], opening [url] (null while [term] is blank); [keyword] when the
     * query picked it by its keyword ([keywordTarget]).
     */
    data class Target(val name: String, val term: String, val url: String?, val keyword: Boolean) : SearchResult
}

/**
 * What the search screen's Search with and Quick results items show for [query]; none while it is blank. When it starts with an enabled target's keyword
 * ([keywordTarget]), only that target's search for the rest. Else the calculator's answer when it has one, the web
 * search when [search] has an engine, then each enabled target with a valid url, in [search]'s order.
 */
fun searchResults(query: String, search: SearchConfig): List<SearchResult> {
    if (query.isBlank()) return emptyList()
    keywordTarget(query, search.targets)?.let { (target, term) ->
        return listOf(SearchResult.Target(target.name, term, target.urlFor(term), keyword = true))
    }
    val engine = search.searchEngineName()
    val url = search.webSearchUrl(query)
    val term = query.trim()
    val targets = search.targets.filter { it.enabled }.mapNotNull { target ->
        target.urlFor(term)?.let { SearchResult.Target(target.name, term, it, keyword = false) }
    }
    return listOfNotNull(
        calculate(query)?.let { SearchResult.Calculation(it) },
        if (engine != null && url != null) SearchResult.WebSearch(engine, url) else null,
    ) + targets
}

/** Copies the calculator's [result] to the clipboard; below API 33, which confirms a copy itself, says so in a toast. */
internal fun copyResult(context: Context, result: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(result, result))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, context.getString(R.string.copied_result, result), Toast.LENGTH_SHORT).show()
    }
}

/**
 * Opens [url] in the default browser, or with whatever handles it when there is none, which a toast says; whether it
 * opened. The default browser is named so an app claiming the URL doesn't take it.
 */
internal fun openWebSearch(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    defaultBrowser(context.packageManager)?.let { intent.setPackage(it) }
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_browser_found, Toast.LENGTH_SHORT).show()
        false
    }
}

/**
 * Opens a search target's [url] with the app that claims it, else the default browser: no package is named. Whether it
 * opened; when nothing can, a toast says so.
 */
internal fun openTarget(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        false
    }
}

/** The default browser's package, or null when there is none or no default (the system's chooser, `android`, answers). */
internal fun defaultBrowser(packageManager: PackageManager): String? {
    val browse = Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    return packageManager.resolveActivity(browse, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf { it != "android" }
}
