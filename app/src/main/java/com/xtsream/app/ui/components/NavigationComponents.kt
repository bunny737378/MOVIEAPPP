package com.xtsream.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.provider.data.ProviderInfo

enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    Home("Home", Icons.Filled.Home, Icons.Outlined.Home),
    Search("Search", Icons.Filled.Search, Icons.Outlined.Search),
    Library("Library", AppIcons.Bookmarks, AppIcons.BookmarksOutlined),
    Providers("Providers", AppIcons.Extension, AppIcons.Extension),
    Settings("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

/**
 * Genuine frosted-glass bottom navigation bar sampling & blurring live content behind it.
 */
@Composable
fun AppBottomBar(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    modifier: Modifier = Modifier
) {
    GlassBackdropBox(
        glassState = glassState,
        blurRadiusDp = blurRadiusDp,
        tintColor = AppColors.NavBarBg.copy(alpha = 0.56f),
        topSpecularColor = Color.White.copy(alpha = 0.14f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("app_bottom_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 0.6.dp, color = Color.White.copy(alpha = 0.12f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(60.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MainTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val tint = if (isSelected) AppColors.Primary else AppColors.TextSecondary.copy(alpha = 0.72f)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("nav_tab_${tab.name.lowercase()}")
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelectTab(tab) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(23.dp)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            color = tint,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderPickerSheet(
    providers: List<ProviderInfo>,
    activeProvider: ProviderInfo?,
    onSelect: (ProviderInfo) -> Unit,
    onManageProviders: () -> Unit,
    onDismiss: () -> Unit
) {
    val gridRows = remember(providers) { providers.chunked(2) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = AppColors.BorderStrong) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Switch Provider",
                    color = AppColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = {
                    onDismiss()
                    onManageProviders()
                }) {
                    Text("Manage", color = AppColors.Primary, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(thickness = 0.5.dp, color = AppColors.Divider)

            LazyColumn(
                modifier = Modifier.heightIn(max = 400.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(gridRows.size, key = { "prov_row_$it" }) { rowIdx ->
                    val rowItems = gridRows[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { info ->
                            val isSelected = activeProvider?.key == info.key
                            val metaSubtitle = listOfNotNull(
                                if (info.isStremio) "Stremio" else if (info.isDuplicateName) info.sourceLabel else null,
                                info.lang.uppercase().takeIf { it.isNotBlank() && !info.isStremio }
                            ).joinToString(" • ")

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(66.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) AppColors.Primary else AppColors.SurfaceCard)
                                    .border(
                                        width = if (isSelected) 0.dp else 0.75.dp,
                                        color = if (isSelected) Color.Transparent else AppColors.Border,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        onSelect(info)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                AutoFitGridText(
                                    text = info.shortDisplayName,
                                    color = if (isSelected) AppColors.OnPrimary else AppColors.TextPrimary,
                                    maxFontSizeSp = 13.5f,
                                    minFontSizeSp = 9f,
                                    maxLines = 2,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                                )
                                if (metaSubtitle.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = metaSubtitle,
                                        color = if (isSelected) AppColors.OnPrimary.copy(alpha = 0.72f) else AppColors.TextMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        repeat(2 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
