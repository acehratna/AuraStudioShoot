package com.aura.studioshoot.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun BurstPickerOverlay(
    frames: List<ByteArray>,
    onSaveSelected: (List<ByteArray>) -> Unit,
    onDiscard: () -> Unit
) {
    val selectedIndices = remember(frames) {
        mutableStateListOf<Int>().apply { add(0) }
    }
    var previewIndex by remember(frames) { mutableIntStateOf(0) }

    val thumbs = remember(frames) {
        frames.map { bytes ->
            val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }
    }

    val activePreview: Bitmap? = remember(previewIndex, frames) {
        val bytes = frames.getOrNull(previewIndex) ?: return@remember null
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF5050608))
            .systemBarsPadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PILIH FOTO (${selectedIndices.size}/${frames.size})",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "HAPUS SEMUA",
                color = Color(0xFFFF5E7E),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onDiscard)
            )
        }

        // Pratinjau Besar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (activePreview != null) {
                Image(
                    bitmap = activePreview.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            val isSel = selectedIndices.contains(previewIndex)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (isSel) Color(0xFF00E676) else Color(0xAA000000))
                    .border(1.dp, if (isSel) Color(0xFF00E676) else Color.White, RoundedCornerShape(50))
                    .clickable {
                        if (isSel) selectedIndices.remove(previewIndex)
                        else selectedIndices.add(previewIndex)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (isSel) "✓ DIPILIH" else "+ PILIH",
                    color = if (isSel) Color.Black else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Grid Thumbnail
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.height(140.dp)
        ) {
            itemsIndexed(thumbs) { index, bmp ->
                val isSelected = selectedIndices.contains(index)
                val isPreview = previewIndex == index
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .border(
                            width = if (isPreview) 2.dp else 1.dp,
                            color = when {
                                isSelected -> Color(0xFF00E676)
                                isPreview -> Color(0xFF00E5FF)
                                else -> Color(0x33FFFFFF)
                            },
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable {
                            if (previewIndex == index) {
                                if (isSelected) selectedIndices.remove(index)
                                else selectedIndices.add(index)
                            } else {
                                previewIndex = index
                            }
                        }
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF00E676)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("✓", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Tombol Simpan Terpilih
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(if (selectedIndices.isNotEmpty()) Color(0xFF00E5FF) else Color(0x44FFFFFF))
                .clickable(enabled = selectedIndices.isNotEmpty()) {
                    val chosen = selectedIndices.sorted().mapNotNull { frames.getOrNull(it) }
                    onSaveSelected(chosen)
                }
                .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "SIMPAN ${selectedIndices.size} FOTO TERPILIH",
                color = Color.Black,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
