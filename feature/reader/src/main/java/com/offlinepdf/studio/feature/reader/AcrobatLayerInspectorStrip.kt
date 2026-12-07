package com.offlinepdf.studio.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offlinepdf.studio.core.pdf.PdfEditAnnotation

private val LayerBarBg = Color(0xFF12141A)
private val LayerCardBg = Color(0xFF1B1F2A)
private val LayerAccent = Color(0xFF2B84F6)

/**
 * Acrobat Pro-style Layer-to-Layer Inspector Bar:
 * - Zero overlapping buttons: every interactive target has >= 44dp touch height and clean spacing.
 * - Lets the user inspect, select, re-order/bring-forward, lock/unlock, duplicate, or delete
 *   individual text, image, ink, shape, or sticky-note layers on the active page.
 */
@Composable
internal fun AcrobatLayerInspectorStrip(
    pageAnnotations: List<PdfEditAnnotation>,
    selectedAnnotationId: String?,
    lockedLayerIds: Set<String>,
    hiddenLayerIds: Set<String>,
    onSelectLayer: (String) -> Unit,
    onBringForward: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onDuplicateLayer: (String) -> Unit,
    onDeleteLayer: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (pageAnnotations.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(LayerBarBg)
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Layers,
                    contentDescription = null,
                    tint = LayerAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Layers (${pageAnnotations.size})",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Text(
                text = "Tap layer to focus",
                color = Color(0xFF9CA3AF),
                fontSize = 11.sp,
                maxLines = 1,
                softWrap = false
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            pageAnnotations.forEachIndexed { idx, layer ->
                val isSelected = layer.id == selectedAnnotationId
                val isLocked = layer.id in lockedLayerIds
                val isHidden = layer.id in hiddenLayerIds
                val title = when (layer) {
                    is PdfEditAnnotation.FreeText -> layer.text.ifBlank { "Text #${idx + 1}" }
                    is PdfEditAnnotation.ImageStamp -> "Image #${idx + 1}"
                    is PdfEditAnnotation.Ink -> if (layer.isSignature) "Signature #${idx + 1}" else "Ink #${idx + 1}"
                    is PdfEditAnnotation.Shape -> "${layer.kind.name} #${idx + 1}"
                    is PdfEditAnnotation.Markup -> "${layer.kind.name} #${idx + 1}"
                    is PdfEditAnnotation.StickyNote -> "Note: ${layer.text}"
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) LayerAccent.copy(alpha = 0.22f) else LayerCardBg,
                    modifier = Modifier
                        .height(44.dp)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) LayerAccent else Color(0xFF2B303C),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectLayer(layer.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = title,
                            color = if (isHidden) Color(0xFF6B7280) else Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(88.dp)
                        )
                        if (isSelected && idx < pageAnnotations.lastIndex) {
                            IconButton(
                                onClick = { onBringForward(layer.id) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Bring Forward",
                                    tint = LayerAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onToggleLock(layer.id) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                contentDescription = if (isLocked) "Unlock Layer" else "Lock Layer",
                                tint = if (isLocked) Color(0xFFF59E0B) else Color(0xFF9CA3AF),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { onToggleVisibility(layer.id) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (isHidden) "Show Layer" else "Hide Layer",
                                tint = Color(0xFF9CA3AF),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { onDuplicateLayer(layer.id) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Duplicate Layer",
                                tint = Color(0xFFD1D5DB),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { onDeleteLayer(layer.id) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete Layer",
                                tint = Color(0xFFFF6B6B),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
