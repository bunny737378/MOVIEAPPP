package wot.kairo.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.M3InlineSpinner
import wot.kairo.app.ui.components.buildCoilRequest
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.app.ui.theme.LocalAppFontFamily
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.InstalledPluginInfo
import wot.kairo.provider.data.ProviderInfo
import wot.kairo.provider.data.RepoInfo
import wot.kairo.provider.data.SitePluginInfo
import wot.kairo.provider.data.StremioAddonInfo
import java.io.File

@Composable
internal fun SourceAddInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isAdding: Boolean,
    installProgress: Float? = null,
    onSubmit: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColors.SurfaceCard)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = AppIcons.Link,
                    contentDescription = null,
                    tint = AppColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    enabled = !isAdding,
                    textStyle = TextStyle(
                        color = AppColors.TextPrimary,
                        fontSize = 14.sp,
                        fontFamily = LocalAppFontFamily.current
                    ),
                    cursorBrush = SolidColor(AppColors.Primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("providers_source_input"),
                    decorationBox = { inner ->
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                color = AppColors.TextMuted,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        inner()
                    }
                )
                if (value.isNotEmpty() && !isAdding) {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(AppIcons.Close, "Clear", tint = AppColors.TextMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Button(
                onClick = onSubmit,
                enabled = value.isNotBlank() && !isAdding,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Primary,
                    contentColor = AppColors.OnPrimary,
                    disabledContainerColor = AppColors.SurfaceCard,
                    disabledContentColor = AppColors.TextMuted
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("providers_source_add_button")
            ) {
                if (isAdding) {
                    M3InlineSpinner(size = 18.dp, color = AppColors.Primary)
                } else {
                    Icon(AppIcons.Add, null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
            }
        }

        if (isAdding && installProgress != null) {
            val pct = (installProgress.coerceIn(0f, 1f) * 100f).toInt()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(AppColors.SurfaceCard)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(installProgress.coerceIn(0.03f, 1f))
                            .clip(CircleShape)
                            .background(AppColors.Primary)
                    )
                }
                Text(
                    text = if (pct > 0) "Downloading $pct%" else "Downloading...",
                    color = AppColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
internal fun RepositoryFlatItem(
    repo: RepoInfo,
    isExpanded: Boolean,
    isLoading: Boolean,
    plugins: List<SitePluginInfo>,
    filterQuery: String,
    onFilterChange: (String) -> Unit,
    installingKeys: Set<String>,
    installProgressMap: Map<String, Float> = emptyMap(),
    onToggleExpand: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
    onInstall: (SitePluginInfo) -> Unit,
    onUninstall: (SitePluginInfo) -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.SurfaceCard)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleExpand() }
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!repo.iconUrl.isNullOrBlank()) {
                AsyncImage(
                    model = buildCoilRequest(context, repo.iconUrl),
                    contentDescription = repo.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(AppColors.SurfaceElevated)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(AppColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.FolderOpen,
                        contentDescription = null,
                        tint = AppColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = repo.name.ifBlank { "Repository" },
                    color = AppColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = repo.description?.takeIf { it.isNotBlank() } ?: repo.url,
                    color = AppColors.TextMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isExpanded) {
                IconButton(onClick = onRefresh) {
                    Icon(AppIcons.Refresh, "Refresh", tint = AppColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = onDelete) {
                Icon(AppIcons.Delete, "Remove", tint = AppColors.TextMuted, modifier = Modifier.size(17.dp))
            }
            Icon(
                imageVector = if (isExpanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                contentDescription = null,
                tint = AppColors.TextSecondary,
                modifier = Modifier.size(19.dp)
            )
        }

        AnimatedVisibility(visible = isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppColors.Surface)
            ) {
                if (isLoading && plugins.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        M3InlineSpinner(size = 20.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Loading extensions...", color = AppColors.TextSecondary, fontSize = 13.sp)
                    }
                } else if (plugins.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No extensions found in this repository.", color = AppColors.TextMuted, fontSize = 13.sp)
                    }
                } else {
                    if (plugins.size > 5) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(AppColors.SurfaceCard)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(AppIcons.Search, null, tint = AppColors.TextMuted, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            BasicTextField(
                                value = filterQuery,
                                onValueChange = onFilterChange,
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = AppColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontFamily = LocalAppFontFamily.current
                                ),
                                cursorBrush = SolidColor(AppColors.Primary),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (filterQuery.isEmpty()) {
                                        Text("Filter ${plugins.size} extensions...", color = AppColors.TextMuted, fontSize = 12.5.sp)
                                    }
                                    inner()
                                }
                            )
                            if (filterQuery.isNotEmpty()) {
                                IconButton(onClick = { onFilterChange("") }) {
                                    Icon(AppIcons.Close, "Clear", tint = AppColors.TextMuted, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }

                    val filtered = remember(plugins, filterQuery) {
                        if (filterQuery.isBlank()) plugins
                        else plugins.filter { p ->
                            p.name.contains(filterQuery, ignoreCase = true) ||
                                p.internalName.contains(filterQuery, ignoreCase = true) ||
                                (p.language?.contains(filterQuery, ignoreCase = true) == true) ||
                                (p.description?.contains(filterQuery, ignoreCase = true) == true)
                        }
                    }

                    filtered.forEach { plugin ->
                        val installKey = "${repo.url}::${plugin.internalName}"
                        val isInstalling = installKey in installingKeys
                        val installedVer = ProviderController.installedVersion(repo.url, plugin.internalName, plugin.url)
                        val isInstalled = ProviderController.isPluginInstalled(repo.url, plugin.internalName, plugin.url)
                        val hasUpdate = isInstalled && installedVer != null && plugin.version > installedVer

                        SitePluginFlatRow(
                            plugin = plugin,
                            repoNameBadge = null,
                            isInstalled = isInstalled,
                            hasUpdate = hasUpdate,
                            isInstalling = isInstalling,
                            installProgress = installProgressMap[installKey],
                            onInstall = { onInstall(plugin) },
                            onUninstall = { onUninstall(plugin) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SitePluginFlatRow(
    plugin: SitePluginInfo,
    repoNameBadge: String?,
    isInstalled: Boolean,
    hasUpdate: Boolean,
    isInstalling: Boolean,
    installProgress: Float? = null,
    onInstall: () -> Unit,
    onUninstall: () -> Unit
) {
    val statusColor = when (plugin.status) {
        1 -> AppColors.Success
        2 -> AppColors.Warning
        3 -> AppColors.DubBlue
        else -> AppColors.Danger
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CachedIconTile(
                cachedPath = null,
                remoteUrl = plugin.iconUrl,
                contentDescription = plugin.name,
                size = 36
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = plugin.name,
                        color = AppColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val langText = plugin.language?.takeIf { it.isNotBlank() }
                    if (langText != null) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = langText.uppercase(),
                            color = AppColors.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                val metaParts = buildList {
                    if (!repoNameBadge.isNullOrBlank()) add(repoNameBadge)
                    if (plugin.version > 0) add("v${plugin.version}")
                    val types = plugin.tvTypes.take(3)
                    if (types.isNotEmpty()) add(types.joinToString(", "))
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        color = AppColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (isInstalling) {
                val pct = ((installProgress ?: 0f).coerceIn(0f, 1f) * 100f).toInt()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (pct > 0) {
                        Text(
                            text = "$pct%",
                            color = AppColors.Primary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    M3InlineSpinner(size = 18.dp)
                }
            } else if (hasUpdate) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onInstall) {
                        Text("Update", color = AppColors.Warning, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onUninstall) {
                        Icon(AppIcons.Delete, "Uninstall", tint = AppColors.TextMuted, modifier = Modifier.size(17.dp))
                    }
                }
            } else if (isInstalled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Check, "Installed", tint = AppColors.Success, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(onClick = onUninstall) {
                        Icon(AppIcons.Delete, "Uninstall", tint = AppColors.TextMuted, modifier = Modifier.size(17.dp))
                    }
                }
            } else {
                Button(
                    onClick = onInstall,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.SurfaceElevated,
                        contentColor = AppColors.Primary
                    ),
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(AppIcons.Download, null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Install", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (isInstalling && installProgress != null) {
            val fill = installProgress.coerceIn(0.03f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 62.dp, end = 14.dp, bottom = 8.dp)
                    .height(3.5.dp)
                    .clip(CircleShape)
                    .background(AppColors.SurfaceCard)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fill)
                        .clip(CircleShape)
                        .background(AppColors.Primary)
                )
            }
        }
    }
}

@Composable
internal fun InstalledExtensionFlatRow(
    info: InstalledPluginInfo,
    activeProviderKey: String?,
    onSelectEntry: (ProviderInfo) -> Unit,
    onOpenSettings: (() -> Unit)?,
    onUninstall: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.SurfaceCard)
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CachedIconTile(
                cachedPath = info.cachedIconPath,
                remoteUrl = info.iconUrl,
                contentDescription = info.internalName,
                size = 38
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = info.internalName,
                    color = AppColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        if (info.version > 0) append("v${info.version} • ")
                        append(info.sourceLabel.ifBlank { if (info.isOnline) "Installed .cs3" else "Local .cs3" })
                    },
                    color = AppColors.TextMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onOpenSettings != null) {
                IconButton(onClick = onOpenSettings) {
                    Icon(AppIcons.SettingsOutlined, "Extension settings", tint = AppColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = onUninstall) {
                Icon(AppIcons.Delete, "Remove", tint = AppColors.Danger, modifier = Modifier.size(18.dp))
            }
        }

        if (info.providedEntries.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.padding(start = 50.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                info.providedEntries.take(4).forEach { entry ->
                    val isActive = entry.key == activeProviderKey
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(if (isActive) AppColors.Primary else AppColors.SurfaceElevated)
                            .clickable { onSelectEntry(entry) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isActive) {
                            Icon(AppIcons.Check, null, tint = AppColors.OnPrimary, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = entry.displayName,
                            color = if (isActive) AppColors.OnPrimary else AppColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun StremioAddonFlatRow(
    addon: StremioAddonInfo,
    providerEntry: ProviderInfo?,
    isActiveProvider: Boolean,
    isRefreshing: Boolean,
    onSelectAsActive: (ProviderInfo) -> Unit,
    onConfigure: (() -> Unit)?,
    onToggleEnabled: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val cachedIcon = remember(addon.logo) {
        ProviderController.getCachedIconPath(context, addon.logo)
    }
    val resources = remember(addon.resourceNames) {
        addon.resourceNames.map { r ->
            when (r.lowercase()) {
                "catalog" -> "Catalog"
                "meta" -> "Meta"
                "stream" -> "Stream"
                "subtitles" -> "Subtitles"
                "addon_catalog" -> "Addon Catalog"
                else -> r.replaceFirstChar { it.uppercase() }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.SurfaceCard)
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CachedIconTile(
                cachedPath = cachedIcon,
                remoteUrl = addon.logo,
                contentDescription = addon.name,
                size = 40
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = addon.name,
                        color = if (addon.enabled) AppColors.TextPrimary else AppColors.TextMuted,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "v${addon.version}",
                        color = AppColors.TextMuted,
                        fontSize = 11.sp
                    )
                    if (addon.isBuiltIn) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(AppColors.Accent.copy(alpha = 0.16f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Built-in",
                                color = AppColors.Accent,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                if (addon.configurationRequired) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Configuration required — tap settings icon",
                        color = AppColors.Warning,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (addon.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = addon.description,
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (onConfigure != null) {
                IconButton(onClick = onConfigure) {
                    Icon(
                        imageVector = AppIcons.SettingsOutlined,
                        contentDescription = "Configure addon",
                        tint = if (addon.configurationRequired) AppColors.Warning else AppColors.Primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (isRefreshing) {
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    M3InlineSpinner(size = 18.dp)
                }
            } else {
                IconButton(onClick = onRefresh) {
                    Icon(AppIcons.Refresh, "Refresh", tint = AppColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
            if (!addon.isBuiltIn) {
                IconButton(onClick = onDelete) {
                    Icon(AppIcons.Delete, "Remove", tint = AppColors.Danger, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            resources.take(4).forEach { badge ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppColors.SurfaceElevated)
                        .padding(horizontal = 8.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = badge,
                        color = AppColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (addon.catalogCount > 0) {
                Text(
                    text = "${addon.catalogCount} cat.",
                    color = AppColors.TextMuted,
                    fontSize = 10.sp
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (providerEntry != null && addon.enabled) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .background(if (isActiveProvider) AppColors.Primary else AppColors.SurfaceElevated)
                        .clickable { onSelectAsActive(providerEntry) }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isActiveProvider) {
                        Icon(AppIcons.Check, null, tint = AppColors.OnPrimary, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                    }
                    Text(
                        text = if (isActiveProvider) "Active" else "Use",
                        color = if (isActiveProvider) AppColors.OnPrimary else AppColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = if (addon.enabled) "On" else "Off",
                color = if (addon.enabled) AppColors.Success else AppColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .background(AppColors.SurfaceElevated)
                    .clickable { onToggleEnabled() }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
internal fun CachedIconTile(
    cachedPath: String?,
    remoteUrl: String?,
    contentDescription: String,
    size: Int
) {
    val context = LocalContext.current
    val cachedFile = remember(cachedPath) {
        cachedPath?.let { File(it) }?.takeIf { it.isFile && it.length() > 32L }
    }
    var loadFailed by remember(cachedPath, remoteUrl) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(AppColors.SurfaceElevated),
        contentAlignment = Alignment.Center
    ) {
        val dataModel: Any? = when {
            cachedFile != null -> ImageRequest.Builder(context).data(cachedFile).crossfade(180).build()
            !remoteUrl.isNullOrBlank() -> buildCoilRequest(context, remoteUrl)
            else -> null
        }

        if (dataModel != null && !loadFailed) {
            AsyncImage(
                model = dataModel,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = AppIcons.Extension,
                contentDescription = null,
                tint = AppColors.TextMuted,
                modifier = Modifier.size((size * 0.52f).dp)
            )
        }
    }
}
