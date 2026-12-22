package com.example.accounting_app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.WindowBottomSheet

data class Notice(val name: String, val url: String, val license: String, val modules: List<String>, val files: List<String>)

private fun JSONArray.strings() = List(length()) { getString(it) }

@Composable
fun rememberNotices(): List<Notice> {
    val assets = LocalContext.current.assets
    return produceState(emptyList<Notice>(), assets) {
        value = withContext(Dispatchers.IO) {
            val catalog = JSONArray(assets.open("licenses/catalog.json").bufferedReader().use { it.readText() })
            List(catalog.length()) { i ->
                val entry = catalog.getJSONObject(i)
                Notice(entry.getString("name"), entry.getString("source"), entry.getString("license"),
                    entry.getJSONArray("modules").strings(), entry.getJSONArray("files").strings())
            }
        }
    }.value
}

@Composable
fun NoticeRow(notice: Notice) {
    var open by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    Panel(Modifier.press { open = true }) {
        Column(Modifier.fillMaxWidth().padding(AppSpacing.page), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            SectionTitle(notice.name)
            Text(notice.license, style = fonts.body2, color = muted)
            Text(notice.url.removePrefix("https://"), style = fonts.footnote1, color = scheme.primary)
        }
    }
    if (!open) return
    val assets = LocalContext.current.assets
    val uri = LocalUriHandler.current
    val paragraphs by produceState(emptyList<String>(), notice) {
        value = withContext(Dispatchers.IO) {
            notice.files.flatMap { file ->
                assets.open("licenses/$file").bufferedReader().use { it.readText() }
                    .split("\n\n").filter { it.isNotBlank() }.flatMap { it.chunked(2200) }
            }
        }
    }
    WindowBottomSheet(show = !closing, title = notice.name, modifier = Modifier.fillMaxHeight(.82f),
        backgroundColor = scheme.surfaceContainer, onDismissRequest = { closing = true },
        onDismissFinished = { open = false; closing = false }) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.gap), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Text(notice.license, style = fonts.body1) }
            item {
                SelectionContainer {
                    Text(notice.url, Modifier.press {
                        try { uri.openUri(notice.url) } catch (_: IllegalArgumentException) { /* URL remains selectable. */ }
                    }, color = scheme.primary)
                }
            }
            items(notice.modules) { Text(it, style = fonts.body2) }
            items(paragraphs) { Text(it, color = muted, style = fonts.footnote1) }
        }
    }
}
