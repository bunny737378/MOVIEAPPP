package com.xtsream.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.M3InlineSpinner
import com.xtsream.app.ui.components.StremioConfigureDialog
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.ui.theme.LocalAppFontFamily
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.AddSourceOutcome
import com.xtsream.provider.data.RepoInfo
import com.xtsream.provider.data.SitePluginInfo
import com.xtsream.provider.data.StremioAddonCategoryInfo
import com.xtsream.provider.data.StremioAddonInfo
import kotlinx.coroutines.launch

private enum class ProviderEngineMode(val label: String) {
    CloudStream("CloudStream"),
    Stremio("Stremio")
}

private data class UniversalPluginMatch(
    val repo: RepoInfo,
    val plugin: SitePluginInfo
)

@Composable
fun ProvidersScreen(
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val repositories by ProviderController.repositories.collectAsState()
    val repoPlugins by ProviderController.repoPlugins.collectAsState()
    val loadingRepos by ProviderController.loadingRepos.collectAsState()
    val isPreloadingRepos by ProviderController.isPreloadingRepos.collectAsState()
    val installedPlugins by ProviderController.installedPlugins.collectAsState()
    val loadedProviders by ProviderController.loadedProviders.collectAsState()
    val activeProvider by ProviderController.activeProvider.collectAsState()
    val installingKeys by ProviderController.installingKeys.collectAsState()
    val stremioAddons by ProviderController.stremioAddons.collectAsState()

    var engineMode by remember { mutableStateOf(ProviderEngineMode.CloudStream) }

    // Animated universal title-bar search state
    var isUniversalSearchOpen by remember { mutableStateOf(false) }
    var universalSearchQuery by remember { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }

    // CloudStream state
    var csSourceInput by remember { mutableStateOf("") }
    var isAddingCs by remember { mutableStateOf(false) }
    var csActiveTab by remember { mutableIntStateOf(0) } // 0 = Repositories, 1 = Installed
    var expandedRepoUrl by remember { mutableStateOf<String?>(null) }
    var pluginFilterQuery by remember { mutableStateOf("") }
    var repoPendingDelete by remember { mutableStateOf<RepoInfo?>(null) }

    // Stremio state
    var stremioInput by remember { mutableStateOf("") }
    var isAddingStremio by remember { mutableStateOf(false) }
    var selectedStremioCategory by remember { mutableStateOf(StremioAddonCategoryInfo.All) }
    var stremioPendingDelete by remember { mutableStateOf<StremioAddonInfo?>(null) }
    var refreshingStremioUrl by remember { mutableStateOf<String?>(null) }
    var stremioToConfigure by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Cancel any active background repo preloading if user leaves Providers screen
    DisposableEffect(Unit) {
        onDispose {
            ProviderController.cancelRepoPreload()
        }
    }

    LaunchedEffect(isUniversalSearchOpen) {
        if (isUniversalSearchOpen) {
            runCatching { searchFocusRequester.requestFocus() }
        } else {
            ProviderController.cancelRepoPreload()
        }
    }

    // Only index all repositories when user explicitly types a universal search query
    LaunchedEffect(isUniversalSearchOpen, universalSearchQuery, engineMode) {
        if (engineMode == ProviderEngineMode.CloudStream &&
            isUniversalSearchOpen &&
            universalSearchQuery.isNotBlank() &&
            repositories.isNotEmpty()
        ) {
            ProviderController.preloadAllRepositories(force = false)
        }
    }

    val universalCsMatches = remember(universalSearchQuery, repositories, repoPlugins) {
        val q = universalSearchQuery.trim()
        if (q.isBlank()) return@remember emptyList<UniversalPluginMatch>()
        val repoByUrl = repositories.associateBy { it.url }
        buildList {
            repoPlugins.forEach { (repoUrl, plugins) ->
                val repo = repoByUrl[repoUrl] ?: return@forEach
                plugins.forEach { p ->
                    val matched = p.name.contains(q, ignoreCase = true) ||
                        p.internalName.contains(q, ignoreCase = true) ||
                        (p.language?.contains(q, ignoreCase = true) == true) ||
                        (p.description?.contains(q, ignoreCase = true) == true) ||
                        p.tvTypes.any { it.contains(q, ignoreCase = true) }
                    if (matched) add(UniversalPluginMatch(repo, p))
                }
            }
        }.sortedWith(
            compareByDescending<UniversalPluginMatch> {
                it.plugin.name.startsWith(q, ignoreCase = true) || it.plugin.internalName.startsWith(q, ignoreCase = true)
            }.thenBy { it.plugin.name.lowercase() }
        )
    }

    val filteredStremioAddons = remember(stremioAddons, selectedStremioCategory, universalSearchQuery, isUniversalSearchOpen) {
        val q = if (isUniversalSearchOpen) universalSearchQuery.trim() else ""
        stremioAddons.filter { rec ->
            val matchesCat = rec.matchesCategory(selectedStremioCategory)
            val matchesQ = q.isBlank() ||
                rec.name.contains(q, ignoreCase = true) ||
                rec.description.contains(q, ignoreCase = true) ||
                rec.id.contains(q, ignoreCase = true) ||
                rec.resourceNames.any { it.contains(q, ignoreCase = true) } ||
                rec.catalogSummaries.any { it.contains(q, ignoreCase = true) }
            matchesCat && matchesQ
        }
    }

    fun submitCsSource() {
        val raw = csSourceInput.trim()
        if (raw.isBlank() || isAddingCs) return
        focusManager.clearFocus()
        isAddingCs = true
        scope.launch {
            val result = ProviderController.addSourceFromInput(context, raw)
            isAddingCs = false
            result.onSuccess { res ->
                csSourceInput = ""
                when (res) {
                    is AddSourceOutcome.RepositoryAdded -> {
                        csActiveTab = 0
                        expandedRepoUrl = if (res.isMetaRepoSynced && res.addedChildRepos > 0) null else res.repository.url
                        pluginFilterQuery = ""
                        val message = when {
                            res.isMetaRepoSynced && res.addedChildRepos > 0 ->
                                "Synced ${res.repository.name}: added ${res.addedChildRepos} repositories"
                            res.addedChildRepos > 0 && res.plugins.isNotEmpty() ->
                                "Added ${res.repository.name} (${res.plugins.size} extensions + ${res.addedChildRepos} repos)"
                            res.addedChildRepos > 0 ->
                                "Added ${res.repository.name} (+${res.addedChildRepos} repositories)"
                            else ->
                                "Added \"${res.repository.name}\" (${res.plugins.size} extensions)"
                        }
                        AppToastManager.showSuccess(message)
                    }

                    is AddSourceOutcome.DirectPluginInstalled -> {
                        csActiveTab = if (res.addedRepos > 0) 0 else 1
                        val verb = if (res.wasUpdate) "Updated" else "Installed"
                        val detail = when {
                            res.addedRepos > 0 -> "$verb ${res.pluginName} & added ${res.addedRepos} repositories"
                            res.addedApis.isNotEmpty() -> "$verb ${res.pluginName} (${res.addedApis.joinToString()})"
                            else -> "$verb ${res.pluginName}"
                        }
                        AppToastManager.showSuccess(detail)
                    }
                }
            }.onFailure { err ->
                AppToastManager.showError(err.message ?: "Failed to load \"$raw\"")
            }
        }
    }

    fun submitStremioSource() {
        val raw = stremioInput.trim()
        if (raw.isBlank() || isAddingStremio) return
        focusManager.clearFocus()

        val cleanPath = raw.substringBefore('?').trimEnd('/')
        if (cleanPath.endsWith("/configure", ignoreCase = true)) {
            val cfgUrl = ProviderController.configureStremioUrlFromRawInput(raw) ?: raw
            stremioInput = ""
            stremioToConfigure = "Stremio Addon" to cfgUrl
            return
        }

        isAddingStremio = true
        scope.launch {
            val result = ProviderController.addStremioAddon(context, raw)
            isAddingStremio = false
            result.onSuccess { rec ->
                stremioInput = ""
                if (rec.configurationRequired) {
                    AppToastManager.showSuccess("Added ${rec.name} — opening configuration...")
                    stremioToConfigure = rec.name to rec.configureUrl
                } else {
                    val resSummary = rec.resourceNames.joinToString(", ").ifBlank { "addon" }
                    AppToastManager.showSuccess("Added ${rec.name} ($resSummary)")
                }
            }.onFailure { err ->
                AppToastManager.showError(err.message ?: "Failed to add Stremio addon")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .statusBarsPadding()
    ) {
        AnimatedContent(
            targetState = isUniversalSearchOpen,
            transitionSpec = {
                if (targetState) {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 3 } + scaleIn(tween(220), initialScale = 0.96f))
                        .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { -it / 4 })
                } else {
                    (fadeIn(tween(200)) + slideInHorizontally(tween(220)) { -it / 4 })
                        .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { it / 3 })
                }
            },
            label = "providers_header_search"
        ) { searching ->
            if (!searching) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(start = if (onBack != null) 8.dp else 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(AppIcons.ChevronBack, "Back", tint = AppColors.Primary, modifier = Modifier.size(22.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Providers",
                            color = AppColors.TextPrimary,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val subtitle = if (engineMode == ProviderEngineMode.CloudStream) {
                            "${repositories.size} repositories • ${installedPlugins.size} installed"
                        } else {
                            "${stremioAddons.size} Stremio addon${if (stremioAddons.size == 1) "" else "s"} installed"
                        }
                        Text(
                            text = subtitle,
                            color = AppColors.TextMuted,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(
                        onClick = { isUniversalSearchOpen = true },
                        modifier = Modifier.testTag("providers_search_open_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Search,
                            contentDescription = "Search all extensions",
                            tint = AppColors.Primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColors.SurfaceCard)
                            .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                universalSearchQuery = ""
                                isUniversalSearchOpen = false
                                focusManager.clearFocus()
                            },
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("providers_search_close_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.ChevronBack,
                                contentDescription = "Close search",
                                tint = AppColors.TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        BasicTextField(
                            value = universalSearchQuery,
                            onValueChange = { universalSearchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = AppColors.TextPrimary,
                                fontSize = 14.sp,
                                fontFamily = LocalAppFontFamily.current
                            ),
                            cursorBrush = SolidColor(AppColors.Primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(searchFocusRequester)
                                .testTag("providers_universal_search_input"),
                            decorationBox = { inner ->
                                if (universalSearchQuery.isEmpty()) {
                                    Text(
                                        text = if (engineMode == ProviderEngineMode.CloudStream) {
                                            "Search extensions across all repos..."
                                        } else {
                                            "Search installed Stremio addons..."
                                        },
                                        color = AppColors.TextMuted,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        )
                        if (universalSearchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { universalSearchQuery = "" },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = "Clear",
                                    tint = AppColors.TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Engine Switcher: CloudStream | Stremio
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AppColors.SurfaceCard)
                .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ProviderEngineMode.entries.forEach { mode ->
                val selected = engineMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) AppColors.Primary else Color.Transparent)
                        .clickable { engineMode = mode },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        color = if (selected) AppColors.OnPrimary else AppColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        if (engineMode == ProviderEngineMode.CloudStream && isUniversalSearchOpen && universalSearchQuery.isNotBlank()) {
            HorizontalDivider(thickness = 0.5.dp, color = AppColors.Divider)

            if (isPreloadingRepos || loadingRepos.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AppColors.Surface)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    M3InlineSpinner(size = 15.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Indexing repositories (${repoPlugins.size}/${repositories.size})...",
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            if (universalCsMatches.isEmpty() && !isPreloadingRepos && loadingRepos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(AppIcons.Search, null, tint = AppColors.TextMuted, modifier = Modifier.size(40.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No matching extensions for \"${universalSearchQuery.trim()}\"",
                            color = AppColors.TextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 104.dp)
                ) {
                    item(key = "uni_count") {
                        Text(
                            text = "${universalCsMatches.size} matching extension${if (universalCsMatches.size == 1) "" else "s"}",
                            color = AppColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    itemsIndexed(
                        items = universalCsMatches,
                        key = { idx, it -> "${idx}_${it.repo.url}::${it.plugin.internalName}::${it.plugin.url}" }
                    ) { _, match ->
                        val installKey = "${match.repo.url}::${match.plugin.internalName}"
                        val isInstalling = installKey in installingKeys
                        val installedVer = ProviderController.installedVersion(match.repo.url, match.plugin.internalName, match.plugin.url)
                        val isInstalled = ProviderController.isPluginInstalled(match.repo.url, match.plugin.internalName, match.plugin.url)
                        val hasUpdate = isInstalled && installedVer != null && match.plugin.version > installedVer

                        SitePluginFlatRow(
                            plugin = match.plugin,
                            repoNameBadge = match.repo.name,
                            isInstalled = isInstalled,
                            hasUpdate = hasUpdate,
                            isInstalling = isInstalling,
                            onInstall = {
                                scope.launch {
                                    val res = ProviderController.installPlugin(context, match.plugin)
                                    res.onSuccess { msg -> AppToastManager.showSuccess(msg) }
                                        .onFailure { err -> AppToastManager.showError(err.message ?: "Failed installing ${match.plugin.name}") }
                                }
                            },
                            onUninstall = {
                                scope.launch {
                                    val res = ProviderController.uninstallPlugin(context, match.repo.url, match.plugin.internalName)
                                    res.onSuccess { AppToastManager.showSuccess("Uninstalled ${match.plugin.name}") }
                                        .onFailure { err -> AppToastManager.showError(err.message ?: "Uninstall failed") }
                                }
                            }
                        )
                    }
                }
            }
            return
        }

        if (engineMode == ProviderEngineMode.CloudStream) {
            SourceAddInputBar(
                value = csSourceInput,
                onValueChange = { csSourceInput = it },
                placeholder = "Shortname (megarepo), repo URL, or .cs3 link",
                isAdding = isAddingCs,
                onSubmit = ::submitCsSource
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                ProviderUnderlineTab(
                    label = "Repositories (${repositories.size})",
                    selected = csActiveTab == 0,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("providers_tab_repositories"),
                    onClick = { csActiveTab = 0 }
                )
                ProviderUnderlineTab(
                    label = "Installed (${installedPlugins.size})",
                    selected = csActiveTab == 1,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("providers_tab_installed"),
                    onClick = { csActiveTab = 1 }
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = AppColors.Divider)

            if (csActiveTab == 0) {
                if (repositories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(AppIcons.FolderOpen, null, tint = AppColors.TextMuted, modifier = Modifier.size(44.dp))
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "No Repositories Added",
                                color = AppColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Enter a CloudStream repo shortname (e.g. megarepo), repo.json, plugins.json, or a direct .cs3 URL above.",
                                color = AppColors.TextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp)
                    ) {
                        items(repositories, key = { it.url }) { repo ->
                            val isExpanded = expandedRepoUrl == repo.url
                            val isLoading = repo.url in loadingRepos
                            val plugins = repoPlugins[repo.url].orEmpty()

                            LaunchedEffect(isExpanded, repo.url) {
                                if (isExpanded && !repoPlugins.containsKey(repo.url)) {
                                    ProviderController.loadRepositoryPlugins(repo.url)
                                }
                            }

                            RepositoryFlatItem(
                                repo = repo,
                                isExpanded = isExpanded,
                                isLoading = isLoading,
                                plugins = plugins,
                                filterQuery = if (isExpanded) pluginFilterQuery else "",
                                onFilterChange = { pluginFilterQuery = it },
                                installingKeys = installingKeys,
                                onToggleExpand = {
                                    if (isExpanded) {
                                        expandedRepoUrl = null
                                    } else {
                                        expandedRepoUrl = repo.url
                                        pluginFilterQuery = ""
                                    }
                                },
                                onRefresh = {
                                    scope.launch {
                                        val res = ProviderController.loadRepositoryPlugins(repo.url, force = true)
                                        res.onSuccess { list ->
                                            AppToastManager.showSuccess("Loaded ${list.size} extensions from ${repo.name}")
                                        }.onFailure { err ->
                                            AppToastManager.showError(err.message ?: "Refresh failed")
                                        }
                                    }
                                },
                                onDelete = { repoPendingDelete = repo },
                                onInstall = { plugin ->
                                    scope.launch {
                                        val res = ProviderController.installPlugin(context, plugin)
                                        res.onSuccess { msg -> AppToastManager.showSuccess(msg) }
                                            .onFailure { err -> AppToastManager.showError(err.message ?: "Failed installing ${plugin.name}") }
                                    }
                                },
                                onUninstall = { plugin ->
                                    scope.launch {
                                        val res = ProviderController.uninstallPlugin(context, repo.url, plugin.internalName)
                                        res.onSuccess { AppToastManager.showSuccess("Uninstalled ${plugin.name}") }
                                            .onFailure { err -> AppToastManager.showError(err.message ?: "Uninstall failed") }
                                    }
                                }
                            )
                        }
                    }
                }
            } else {
                if (installedPlugins.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(AppIcons.Extension, null, tint = AppColors.TextMuted, modifier = Modifier.size(44.dp))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No Extensions Installed",
                                color = AppColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Install extensions from a repository or paste a direct .cs3 URL above.",
                                color = AppColors.TextSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp)
                    ) {
                        itemsIndexed(installedPlugins, key = { idx, it -> "${idx}_${it.filePath}" }) { _, info ->
                            InstalledExtensionFlatRow(
                                info = info,
                                activeProviderKey = activeProvider?.key,
                                onSelectEntry = { entry ->
                                    ProviderController.selectProvider(entry.key)
                                    AppToastManager.showSuccess("Active provider: ${entry.displayName}")
                                },
                                onOpenSettings = if (info.hasSettings) {
                                    {
                                        ProviderController.openPluginSettings(context, info.filePath)
                                            .onFailure { err ->
                                                AppToastManager.showError(err.message ?: "Could not open extension settings")
                                            }
                                    }
                                } else null,
                                onUninstall = {
                                    scope.launch {
                                        val res = ProviderController.uninstallPlugin(info.filePath)
                                        res.onSuccess { AppToastManager.showSuccess("Uninstalled ${info.internalName}") }
                                            .onFailure { err -> AppToastManager.showError(err.message ?: "Failed to uninstall") }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        } else {
            SourceAddInputBar(
                value = stremioInput,
                onValueChange = { stremioInput = it },
                placeholder = "Stremio manifest URL (https://.../manifest.json)",
                isAdding = isAddingStremio,
                onSubmit = ::submitStremioSource
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                items(StremioAddonCategoryInfo.entries, key = { it.name }) { category ->
                    val count = remember(stremioAddons, category) {
                        stremioAddons.count { it.matchesCategory(category) }
                    }
                    val selected = selectedStremioCategory == category
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
                            .border(
                                width = if (selected) 0.dp else 0.6.dp,
                                color = if (selected) Color.Transparent else Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(50)
                            )
                            .clickable { selectedStremioCategory = category }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = category.label,
                            color = if (selected) AppColors.OnPrimary else AppColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                        if (count > 0) {
                            Text(
                                text = count.toString(),
                                color = if (selected) AppColors.OnPrimary.copy(alpha = 0.72f) else AppColors.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = AppColors.Divider)

            if (filteredStremioAddons.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(AppIcons.Extension, null, tint = AppColors.TextMuted, modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (stremioAddons.isEmpty()) "No Stremio Addons Installed" else "No Matching Addons",
                            color = AppColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (stremioAddons.isEmpty()) {
                                "Paste any Stremio addon manifest URL (e.g. https://v3-cinemeta.strem.io/manifest.json or stremio://...) above."
                            } else {
                                "No installed Stremio addons match the selected type filter."
                            },
                            color = AppColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp)
                ) {
                    itemsIndexed(filteredStremioAddons, key = { idx, it -> "${idx}_${it.manifestUrl}" }) { _, addon ->
                        val providerEntry = loadedProviders.firstOrNull {
                            it.isStremio && it.sourcePlugin == "stremio::${addon.manifestUrl}"
                        }
                        StremioAddonFlatRow(
                            addon = addon,
                            providerEntry = providerEntry,
                            isActiveProvider = providerEntry != null && providerEntry.key == activeProvider?.key,
                            isRefreshing = refreshingStremioUrl == addon.manifestUrl,
                            onSelectAsActive = { entry ->
                                ProviderController.selectProvider(entry.key)
                                AppToastManager.showSuccess("Active provider: ${entry.displayName}")
                            },
                            onConfigure = if (addon.configurable || addon.configurationRequired) {
                                { stremioToConfigure = addon.name to addon.configureUrl }
                            } else null,
                            onToggleEnabled = {
                                val nowEnabled = ProviderController.toggleStremioAddon(context, addon.manifestUrl)
                                AppToastManager.showSuccess(
                                    if (nowEnabled) "Enabled ${addon.name}" else "Disabled ${addon.name}"
                                )
                            },
                            onRefresh = {
                                scope.launch {
                                    refreshingStremioUrl = addon.manifestUrl
                                    val res = ProviderController.refreshStremioAddon(context, addon.manifestUrl)
                                    refreshingStremioUrl = null
                                    res.onSuccess { updated ->
                                        AppToastManager.showSuccess("Refreshed ${updated.name} v${updated.version}")
                                    }.onFailure { err ->
                                        AppToastManager.showError(err.message ?: "Refresh failed")
                                    }
                                }
                            },
                            onDelete = { stremioPendingDelete = addon }
                        )
                    }
                }
            }
        }
    }

    repoPendingDelete?.let { repo ->
        AlertDialog(
            onDismissRequest = { repoPendingDelete = null },
            containerColor = AppColors.Surface,
            titleContentColor = AppColors.TextPrimary,
            textContentColor = AppColors.TextSecondary,
            title = { Text("Remove Repository?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove \"${repo.name}\" and delete extensions downloaded from it?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = repo
                        repoPendingDelete = null
                        if (expandedRepoUrl == target.url) expandedRepoUrl = null
                        scope.launch {
                            ProviderController.removeRepository(context, target.url)
                            AppToastManager.showSuccess("Removed \"${target.name}\"")
                        }
                    }
                ) {
                    Text("Remove", color = AppColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { repoPendingDelete = null }) {
                    Text("Cancel", color = AppColors.TextSecondary)
                }
            }
        )
    }

    stremioPendingDelete?.let { addon ->
        AlertDialog(
            onDismissRequest = { stremioPendingDelete = null },
            containerColor = AppColors.Surface,
            titleContentColor = AppColors.TextPrimary,
            textContentColor = AppColors.TextSecondary,
            title = { Text("Remove Stremio Addon?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove \"${addon.name}\" from your installed Stremio addons?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = addon
                        stremioPendingDelete = null
                        ProviderController.removeStremioAddon(context, target.manifestUrl)
                        AppToastManager.showSuccess("Removed \"${target.name}\"")
                    }
                ) {
                    Text("Remove", color = AppColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { stremioPendingDelete = null }) {
                    Text("Cancel", color = AppColors.TextSecondary)
                }
            }
        )
    }

    stremioToConfigure?.let { (addonName, cfgUrl) ->
        StremioConfigureDialog(
            addonName = addonName,
            configureUrl = cfgUrl,
            onManifestCaptured = { capturedManifestUrl ->
                stremioToConfigure = null
                isAddingStremio = true
                scope.launch {
                    val res = ProviderController.addStremioAddon(context, capturedManifestUrl)
                    isAddingStremio = false
                    res.onSuccess { rec ->
                        AppToastManager.showSuccess("Configured ${rec.name}")
                    }.onFailure { err ->
                        AppToastManager.showError(err.message ?: "Failed applying configured addon")
                    }
                }
            },
            onDismiss = { stremioToConfigure = null }
        )
    }
}
