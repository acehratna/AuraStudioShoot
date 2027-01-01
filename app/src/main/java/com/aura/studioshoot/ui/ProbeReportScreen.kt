package com.aura.studioshoot.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.studioshoot.core.CameraHardwareInfo
import com.aura.studioshoot.core.CameraProbe
import com.aura.studioshoot.core.DeviceProbeReport

private val OledBlack = Color(0xFF000000)
private val CardSurface = Color(0xFF121417)
private val AuraCyan = Color(0xFF00E5FF)
private val TextMuted = Color(0xFF9EA7B3)

@Composable
fun ProbeReportScreen(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    var report by remember { mutableStateOf<DeviceProbeReport?>(null) }

    LaunchedEffect(Unit) {
        report = CameraProbe.inspectDevice(context)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .systemBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(
                onClick = onBack,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("←", color = AuraCyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AURA HARDWARE PROBE",
                    color = AuraCyan,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                report?.let {
                    Text(
                        text = "${it.manufacturer} ${it.model} • Android ${it.androidVersion}",
                        color = TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            report?.let { current ->
                Button(
                    onClick = { copyReport(context, current.toFullText()) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AuraCyan,
                        contentColor = Color.Black
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text("Salin", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (report == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AuraCyan)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(
                    items = report!!.cameras,
                    key = { it.cameraId }
                ) { cam ->
                    CameraInfoCard(cam)
                }
            }
        }
    }
}

@Composable
private fun CameraInfoCard(cam: CameraHardwareInfo) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = CardSurface,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "Camera ID ${cam.cameraId} — ${cam.facing}",
                color = AuraCyan,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Level: ${cam.hardwareLevel}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = cam.toFormattedReport(),
                color = Color(0xFFD6DCE5),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

private fun copyReport(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText("Aura Camera Probe", text))
    Toast.makeText(context, "Laporan hardware disalin!", Toast.LENGTH_SHORT).show()
}
