package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.life.CityLifeCatalog
import com.example.ui.theme.AsphaltNight
import com.example.ui.theme.AsphaltTextDark
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSlate
import com.example.ui.theme.CockpitSurfaceStrong
import com.example.ui.theme.HudMuted
import com.example.ui.theme.HudWhite
import com.example.ui.theme.ReverseAmber
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalMint

@Composable
fun InventoryOverlay(
    startOnOutfitsTab: Boolean,
    moneyInr: Int,
    energy: Float,
    inventory: Map<String, Int>,
    ownedOutfitIds: Set<String>,
    equippedOutfitId: String,
    onUseItem: (String) -> Unit,
    onEquipOutfit: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember(startOnOutfitsTab) { mutableIntStateOf(if (startOnOutfitsTab) 1 else 0) }
    val ownedOutfits = remember(ownedOutfitIds) {
        CityLifeCatalog.allOutfits().filter { ownedOutfitIds.contains(it.id) }
    }
    val bagItems = remember(inventory) {
        inventory.entries.mapNotNull { (id, qty) ->
            CityLifeCatalog.itemById[id]?.let { it to qty }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AsphaltNight.copy(alpha = 0.76f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .heightIn(max = 350.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(CockpitSurfaceStrong)
                .border(1.dp, CockpitBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        imageVector = if (selectedTab == 1) Icons.Filled.Checkroom else Icons.Filled.Backpack,
                        contentDescription = null,
                        tint = SaffronPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = if (selectedTab == 1) stringResource(R.string.wardrobe_title) else stringResource(R.string.inventory_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = HudWhite
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "₹$moneyInr · ${energy.toInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = SignalMint
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .testTag("inventory_close_button")
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CockpitSlate)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.btn_close_cd),
                            tint = HudWhite
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Tab switcher: ITEMS vs OUTFITS
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabChip(
                    label = stringResource(R.string.tab_items),
                    selected = selectedTab == 0,
                    testTag = "inventory_tab_items",
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                TabChip(
                    label = stringResource(R.string.tab_outfits),
                    selected = selectedTab == 1,
                    testTag = "inventory_tab_outfits",
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (selectedTab == 0) {
                if (bagItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.inventory_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudMuted
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    ) {
                        items(bagItems, key = { it.first.id }) { (item, qty) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(CockpitSlate)
                                    .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${item.name}  x$qty",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = HudWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = item.description,
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                            color = HudMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (item.energyRestore > 0f) {
                                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = ReverseAmber, modifier = Modifier.size(13.dp))
                                            Text(
                                                text = "+${item.energyRestore.toInt()}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = ReverseAmber
                                            )
                                        }
                                    }
                                }
                                if (item.energyRestore > 0f) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = { onUseItem(item.id) },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = SignalMint,
                                            contentColor = AsphaltTextDark
                                        ),
                                        modifier = Modifier
                                            .testTag("use_item_${item.id}")
                                            .height(48.dp)
                                    ) {
                                        Text(stringResource(R.string.btn_use), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f)
                ) {
                    items(ownedOutfits, key = { it.id }) { outfit ->
                        val isEquipped = outfit.id == equippedOutfitId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CockpitSlate)
                                .border(
                                    width = 1.dp,
                                    color = if (isEquipped) SignalMint else CockpitBorder,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = outfit.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = HudWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = outfit.description,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = HudMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { if (!isEquipped) onEquipOutfit(outfit.id) },
                                enabled = !isEquipped,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SignalCyan,
                                    contentColor = AsphaltTextDark,
                                    disabledContainerColor = SignalMint.copy(alpha = 0.22f),
                                    disabledContentColor = SignalMint
                                ),
                                modifier = Modifier
                                    .testTag("equip_outfit_${outfit.id}")
                                    .height(48.dp)
                            ) {
                                if (isEquipped) {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.btn_wearing), style = MaterialTheme.typography.labelMedium)
                                } else {
                                    Text(stringResource(R.string.btn_equip), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .testTag(testTag)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) SaffronPrimary else CockpitSlate)
            .border(1.dp, if (selected) SaffronPrimary else CockpitBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = if (selected) AsphaltTextDark else HudWhite
        )
    }
}
