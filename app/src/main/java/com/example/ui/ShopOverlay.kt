package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.life.CityLifeCatalog
import com.example.life.ItemCategory
import com.example.life.ShopItemSpec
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
fun ShopOverlay(
    placeId: String,
    moneyInr: Int,
    inventory: Map<String, Int>,
    ownedOutfitIds: Set<String>,
    equippedOutfitId: String,
    onBuyItem: (String) -> Unit,
    onEquipOutfit: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val place = remember(placeId) { CityLifeCatalog.placeById[placeId] }
    val products = remember(placeId) { CityLifeCatalog.itemsForPlace(placeId) }
    val accent = remember(place) { Color(place?.markerColorHex ?: 0xFFFF9F43.toInt()) }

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
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(CockpitSurfaceStrong)
                .border(1.dp, CockpitBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            // Header row: Shop icon + title + wallet pill + close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.18f))
                            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Storefront,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = place?.displayName ?: stringResource(R.string.shop_title_default),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = HudWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = place?.shortTag ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(CockpitSlate)
                            .border(1.dp, CockpitBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountBalanceWallet,
                            contentDescription = null,
                            tint = SignalMint,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "₹$moneyInr",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = SignalMint
                        )
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .testTag("shop_close_button")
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

            Spacer(modifier = Modifier.height(10.dp))

            // 2-column responsive product grid for crisp landscape shopping
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                items(products, key = { it.id }) { item ->
                    val isOutfit = item.category == ItemCategory.CLOTHING
                    val isOwned = isOutfit && ownedOutfitIds.contains(item.id)
                    val isEquipped = isOutfit && equippedOutfitId == item.id
                    val qty = inventory[item.id] ?: 0
                    val canAfford = moneyInr >= item.priceInr

                    ShopProductCard(
                        item = item,
                        accent = accent,
                        isOwned = isOwned,
                        isEquipped = isEquipped,
                        ownedQuantity = qty,
                        canAfford = canAfford,
                        onAction = {
                            if (isOwned && !isEquipped) {
                                onEquipOutfit(item.id)
                            } else if (!isOwned) {
                                onBuyItem(item.id)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ShopProductCard(
    item: ShopItemSpec,
    accent: Color,
    isOwned: Boolean,
    isEquipped: Boolean,
    ownedQuantity: Int,
    canAfford: Boolean,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CockpitSlate)
            .border(
                width = 1.dp,
                color = if (isEquipped) SignalMint else CockpitBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accent.copy(alpha = 0.2f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = item.category.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = accent
                )
            }
            when {
                item.energyRestore > 0f -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = ReverseAmber,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "+${item.energyRestore.toInt()}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = ReverseAmber
                        )
                    }
                }
                ownedQuantity > 0 -> {
                    Text(
                        text = "x$ownedQuantity",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = SignalCyan
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = item.name,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = HudWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.description,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = HudMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (item.priceInr == 0) stringResource(R.string.label_free) else "₹${item.priceInr}",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontFeatureSettings = "tnum"
                ),
                color = if (canAfford || isOwned) HudWhite else ReverseAmber
            )

            Button(
                onClick = onAction,
                enabled = !isEquipped && (isOwned || canAfford),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = when {
                        isEquipped -> SignalMint.copy(alpha = 0.25f)
                        isOwned -> SignalCyan
                        else -> SaffronPrimary
                    },
                    contentColor = if (isEquipped) SignalMint else AsphaltTextDark,
                    disabledContainerColor = CockpitSurfaceStrong,
                    disabledContentColor = if (isEquipped) SignalMint else HudMuted
                ),
                modifier = Modifier
                    .testTag("shop_action_${item.id}")
                    .height(48.dp)
            ) {
                if (isEquipped) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.btn_wearing), style = MaterialTheme.typography.labelMedium)
                } else if (isOwned) {
                    Text(stringResource(R.string.btn_equip), style = MaterialTheme.typography.labelMedium)
                } else {
                    Text(stringResource(R.string.btn_buy), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
