package info.proteo.cupcakelims.settings.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.R
import info.proteo.cupcakelims.ui.search.ListSearchField
import info.proteo.cupcakelims.ui.search.matchesSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class OpenSourceLibraryCatalog(
    val libraries: List<OpenSourceLibrary> = emptyList(),
    val licenses: Map<String, OpenSourceLicense> = emptyMap()
)

@Serializable
data class OpenSourceLibrary(
    val uniqueId: String,
    val artifactVersion: String? = null,
    val name: String,
    val description: String? = null,
    val website: String? = null,
    val developers: List<OpenSourceParty> = emptyList(),
    val organization: OpenSourceParty? = null,
    val licenses: List<String> = emptyList()
) {
    val author: String?
        get() = organization?.name?.takeIf { it.isNotBlank() }
            ?: developers.mapNotNull { it.name?.takeIf(String::isNotBlank) }.distinct().joinToString(", ").ifBlank { null }
}

@Serializable
data class OpenSourceParty(val name: String? = null)

@Serializable
data class OpenSourceLicense(
    val name: String,
    val url: String? = null,
    val content: String? = null
)

object OpenSourceLibraryLoader {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): OpenSourceLibraryCatalog {
        val catalog = json.decodeFromString<OpenSourceLibraryCatalog>(text)
        return catalog.copy(
            libraries = catalog.libraries
                .distinctBy { it.uniqueId }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        )
    }

    fun reflow(text: String): String =
        text.replace("\r\n", "\n")
            .split("\n\n")
            .map { paragraph ->
                paragraph.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
            }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")

    fun load(context: Context): OpenSourceLibraryCatalog =
        context.resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { parse(it.readText()) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenSourceLicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val catalog by produceState<OpenSourceLibraryCatalog?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { OpenSourceLibraryLoader.load(context) }
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = remember(catalog, selectedId) {
        catalog?.libraries?.firstOrNull { it.uniqueId == selectedId }
    }

    BackHandler(enabled = selected != null) { selectedId = null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(selected?.name ?: "Open Source Licenses") },
                navigationIcon = {
                    IconButton(onClick = { if (selected != null) selectedId = null else onBack() }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        val loaded = catalog
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                loaded == null -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                selected != null -> LicenseDetail(selected, loaded.licenses, context)
                else -> LibraryList(
                    catalog = loaded,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    onSelect = { selectedId = it.uniqueId }
                )
            }
        }
    }
}

@Composable
private fun LibraryList(
    catalog: OpenSourceLibraryCatalog,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSelect: (OpenSourceLibrary) -> Unit
) {
    val visible = catalog.libraries.filter { library ->
        matchesSearch(
            searchQuery,
            library.name,
            library.uniqueId,
            library.author,
            *library.licenses.map { catalog.licenses[it]?.name ?: it }.toTypedArray()
        )
    }
    LazyColumn(modifier = Modifier.fillMaxSize().testTag("openSourceLicenseList")) {
        item {
            Text(
                "Cupcake is built with the following open source software and third-party components.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
            ListSearchField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = "Search libraries",
                testTag = "openSourceLicenseSearchField"
            )
        }
        items(visible, key = { it.uniqueId }) { library ->
            ListItem(
                headlineContent = { Text(library.name) },
                supportingContent = {
                    Text(
                        listOfNotNull(
                            library.artifactVersion,
                            library.licenses.joinToString(", ") { catalog.licenses[it]?.name ?: it }.ifBlank { null }
                        ).joinToString(" · ")
                    )
                },
                modifier = Modifier
                    .clickable { onSelect(library) }
                    .testTag("openSourceLicenseRow_${library.uniqueId}")
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun LicenseDetail(
    library: OpenSourceLibrary,
    licenses: Map<String, OpenSourceLicense>,
    context: Context
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("openSourceLicenseDetail")
    ) {
        Text(library.uniqueId, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        library.artifactVersion?.let { Text("Version $it", style = MaterialTheme.typography.bodyMedium) }
        library.author?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        library.description?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
        library.website?.takeIf { it.isNotBlank() }?.let { url ->
            TextButton(onClick = { openUrl(context, url) }) { Text("Website") }
        }
        library.licenses.forEach { key ->
            val license = licenses[key]
            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Text(license?.name ?: key, style = MaterialTheme.typography.titleMedium)
            val content = license?.content?.takeIf { it.isNotBlank() }
            if (content != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    OpenSourceLibraryLoader.reflow(content),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            license?.url?.takeIf { it.isNotBlank() }?.let { url ->
                TextButton(onClick = { openUrl(context, url) }) {
                    Text(if (content == null) "View license terms" else "License on the web")
                }
            }
        }
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url)) }
}
