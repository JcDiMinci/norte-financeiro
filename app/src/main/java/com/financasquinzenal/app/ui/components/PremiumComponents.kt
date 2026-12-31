package com.financasquinzenal.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.ui.theme.FinanceTheme

/**
 * Barra de progresso editorial animada, sem indicador de parada (stop dot) do M3.
 */
@Composable
fun EditorialProgressBar(
    progress: Float,
    fillColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 7.dp,
    fillEndColor: Color? = null
) {
    val clampedTarget = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedTarget,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "editorial_progress"
    )
    val animatedFillColor by animateColorAsState(
        targetValue = fillColor,
        animationSpec = tween(durationMillis = 280),
        label = "editorial_progress_color"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
    ) {
        val radius = size.height / 2f
        val corner = CornerRadius(radius, radius)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = corner
        )
        if (animatedProgress > 0.002f) {
            val fillWidth = (size.width * animatedProgress).coerceAtLeast(size.height)
            if (fillEndColor != null) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(animatedFillColor, fillEndColor),
                        startX = 0f,
                        endX = fillWidth
                    ),
                    topLeft = Offset.Zero,
                    size = Size(fillWidth, size.height),
                    cornerRadius = corner
                )
            } else {
                drawRoundRect(
                    color = animatedFillColor,
                    topLeft = Offset.Zero,
                    size = Size(fillWidth, size.height),
                    cornerRadius = corner
                )
            }
        }
    }
}

/**
 * Micro-badge editorial em formato cápsula para status e alertas sutis.
 */
@Composable
fun EditorialPillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    borderColor: Color? = null
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        border = borderColor?.let { BorderStroke(1.dp, it) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Controle segmentado editorial com pílula elevada (estilo Apple / Revolut).
 */
@Composable
fun EditorialSegmentedTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors
    val fontScale = LocalDensity.current.fontScale
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = colors.cardSecondary,
        border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val selected = selectedIndex == idx
                val pillColor by animateColorAsState(
                    targetValue = if (selected) colors.primary else Color.Transparent,
                    animationSpec = tween(220),
                    label = "seg_bg_$idx"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) colors.onPrimary else colors.textSecondary,
                    animationSpec = tween(220),
                    label = "seg_tx_$idx"
                )
                val elevMod = if (selected && !colors.isDark) {
                    Modifier.shadow(
                        elevation = 3.dp,
                        shape = CircleShape,
                        ambientColor = colors.primary.copy(alpha = 0.25f),
                        spotColor = colors.primary.copy(alpha = 0.25f)
                    )
                } else {
                    Modifier
                }
                var tabFontSize by remember(label, fontScale, options.size) { mutableStateOf(12.sp) }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .then(elevMod)
                        .clip(CircleShape)
                        .background(pillColor)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelected(idx) }
                        )
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = tabFontSize,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (result.hasVisualOverflow && tabFontSize.value > 8.6f) {
                                tabFontSize = (tabFontSize.value * 0.90f).coerceAtLeast(8.5f).sp
                            }
                        }
                    )
                }
            }
        }
    }
}

/**
 * Menu de ações secundárias (Editar / Excluir) para manter os cards limpos e evitar toques acidentais.
 */
@Composable
fun CardOverflowMenu(
    contentDescription: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    editLabel: String = "Editar",
    deleteLabel: String = "Excluir"
) {
    val colors = FinanceTheme.colors
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = contentDescription,
                tint = colors.tx2,
                modifier = Modifier.size(20.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = colors.card,
            border = BorderStroke(1.dp, colors.line.copy(alpha = 0.85f))
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = editLabel,
                        fontWeight = FontWeight.Medium,
                        color = colors.tx
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        tint = colors.tx2,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    expanded = false
                    onEdit()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = deleteLabel,
                        fontWeight = FontWeight.Medium,
                        color = colors.despesa
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = null,
                        tint = colors.despesa,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    expanded = false
                    onDelete()
                }
            )
        }
    }
}
