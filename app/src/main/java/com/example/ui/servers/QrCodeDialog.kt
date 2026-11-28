package com.example.ui.servers

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.parser.ShareLinkParser
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import com.example.util.QrCodeUtils

@Composable
fun QrCodeDialog(
    profile: Profile,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val shareLink = profile.rawShareLink.ifEmpty {
        when (profile.protocol) {
            ProtocolType.VLESS -> ShareLinkParser.generateVless(profile)
            ProtocolType.VMESS -> ShareLinkParser.generateVmess(profile)
            ProtocolType.TROJAN -> ShareLinkParser.generateTrojan(profile)
            ProtocolType.SHADOWSOCKS -> ShareLinkParser.generateShadowsocks(profile)
            else -> "vless://${profile.uuid}@${profile.serverAddress}:${profile.serverPort}#${profile.name}"
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.dp
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${profile.protocol.name} • ${profile.serverAddress}:${profile.serverPort}",
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.CyanNeon
                )

                Spacer(modifier = Modifier.height(18.dp))

                // High-contrast QR card container with Canvas QR renderer
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    QrCodeCanvas(
                        content = shareLink,
                        modifier = Modifier.size(196.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Scan with any V2Ray/Xray/Sing-box client",
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = OrcaTokens.TextSecondary)
                    }

                    Button(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Proxy Link", shareLink))
                            Toast.makeText(context, "Share link copied to clipboard", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy Link", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
fun QrCodeCanvas(
    content: String,
    modifier: Modifier = Modifier
) {
    val matrix = remember(content) { QrCodeUtils.encodeQrMatrix(content) }
    Canvas(modifier = modifier) {
        if (matrix == null || matrix.width <= 0 || matrix.height <= 0) {
            return@Canvas
        }
        val cellWidth = size.width / matrix.width.toFloat()
        val cellHeight = size.height / matrix.height.toFloat()

        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * cellWidth, y * cellHeight),
                        size = Size(cellWidth + 0.35f, cellHeight + 0.35f)
                    )
                }
            }
        }
    }
}
