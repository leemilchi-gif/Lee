package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.ScanResultEntity
import com.example.ui.theme.GradeCorrect
import com.example.ui.theme.GradeWarning
import com.example.ui.theme.GradeWrong
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TealPrimary

@Composable
fun ScoreDistributionChart(
    scans: List<ScanResultEntity>,
    modifier: Modifier = Modifier
) {
    val buckets = IntArray(4)
    scans.forEach { scan ->
        val ratio = if (scan.maxScore > 0) (scan.totalScore / scan.maxScore) * 10.0 else 0.0
        when {
            ratio < 5.0 -> buckets[0]++
            ratio < 6.5 -> buckets[1]++
            ratio < 8.0 -> buckets[2]++
            else -> buckets[3]++
        }
    }
    val maxBucket = (buckets.maxOrNull() ?: 1).coerceAtLeast(1)
    val labels = listOf("< 5,0", "5–6,4", "6,5–7,9", "8–10")
    val barColors: List<Color> = listOf(GradeWrong, GradeWarning, TealPrimary, GradeCorrect)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("score_distribution_chart"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Phổ điểm quy đổi thang 10",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                buckets.forEachIndexed { idx, count ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = barColors[idx]
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
            ) {
                val colW = size.width / 4f
                val barW = colW * 0.56f
                buckets.forEachIndexed { idx, count ->
                    val frac = count.toFloat() / maxBucket.toFloat()
                    val h = (size.height * frac).coerceAtLeast(if (count > 0) 8f else 3f)
                    val x = idx * colW + (colW - barW) / 2f
                    val y = size.height - h
                    drawRoundRect(
                        color = if (count > 0) barColors[idx] else barColors[idx].copy(alpha = 0.2f),
                        topLeft = Offset(x, y),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                labels.forEach { label ->
                    Text(
                        text = label,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
