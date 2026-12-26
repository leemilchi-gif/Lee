package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.omr.ScoringEngine
import com.example.omr.SheetTemplateType

data class ExamPreset(
    val label: String,
    val subject: String,
    val p1Count: Int,
    val p1Point: Double,
    val p2Count: Int,
    val p2MaxPoint: Double,
    val p3Count: Int,
    val p3Point: Double
)

val EXAM_2025_PRESETS = listOf(
    ExamPreset("Toán 2025", "Toán", 12, 0.25, 4, 1.0, 6, 0.5),
    ExamPreset("Lý / Hóa / Sinh", "Khoa học tự nhiên", 18, 0.25, 4, 1.0, 6, 0.25),
    ExamPreset("Sử / Địa / KTPL", "Khoa học xã hội", 24, 0.25, 4, 1.0, 0, 0.0),
    ExamPreset("Ngoại ngữ 40", "Ngoại ngữ", 40, 0.25, 0, 0.0, 0, 0.0)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateExamDialog(
    initialPreset: ExamPreset? = null,
    initialTemplate: SheetTemplateType = SheetTemplateType.BGD_COLOR,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        subject: String,
        p1Count: Int,
        p1Point: Double,
        p2Count: Int,
        p2MaxPoint: Double,
        p2Progressive: Boolean,
        p3Count: Int,
        p3Point: Double,
        templateType: SheetTemplateType
    ) -> Unit
) {
    var name by remember { mutableStateOf(initialPreset?.let { "Kiểm tra ${it.subject}" } ?: "") }
    var subject by remember { mutableStateOf(initialPreset?.subject ?: "Toán") }
    var selectedTemplate by remember { mutableStateOf(initialTemplate) }
    var p1Count by remember { mutableStateOf((initialPreset?.p1Count ?: 12).toString()) }
    var p1Point by remember { mutableStateOf((initialPreset?.p1Point ?: 0.25).toString()) }
    var p2Count by remember { mutableStateOf((initialPreset?.p2Count ?: 4).toString()) }
    var p2MaxPoint by remember { mutableStateOf((initialPreset?.p2MaxPoint ?: 1.0).toString()) }
    var p2Progressive by remember { mutableStateOf(true) }
    var p3Count by remember { mutableStateOf((initialPreset?.p3Count ?: 6).toString()) }
    var p3Point by remember { mutableStateOf((initialPreset?.p3Point ?: 0.5).toString()) }
    var selectedPresetLabel by remember { mutableStateOf(initialPreset?.label ?: "Toán 2025") }

    val previewMax = ScoringEngine.ExamConfig(
        p1Count = p1Count.toIntOrNull()?.coerceIn(0, 40) ?: 0,
        p1Point = p1Point.replace(',', '.').toDoubleOrNull() ?: 0.0,
        p2Count = p2Count.toIntOrNull()?.coerceIn(0, 8) ?: 0,
        p2MaxPoint = p2MaxPoint.replace(',', '.').toDoubleOrNull() ?: 0.0,
        p2Progressive = p2Progressive,
        p3Count = p3Count.toIntOrNull()?.coerceIn(0, 6) ?: 0,
        p3Point = p3Point.replace(',', '.').toDoubleOrNull() ?: 0.0
    ).maxPossibleScore()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Tạo bài thi mới",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Chọn mẫu giấy thi",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TemplateSelectorRow(
                    selected = selectedTemplate,
                    onSelect = { selectedTemplate = it }
                )

                Text(
                    text = "Chọn nhanh cấu trúc 2025",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    EXAM_2025_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = selectedPresetLabel == preset.label,
                            onClick = {
                                selectedPresetLabel = preset.label
                                subject = preset.subject
                                p1Count = preset.p1Count.toString()
                                p1Point = preset.p1Point.toString()
                                p2Count = preset.p2Count.toString()
                                p2MaxPoint = preset.p2MaxPoint.toString()
                                p3Count = preset.p3Count.toString()
                                p3Point = preset.p3Point.toString()
                                if (name.isBlank()) name = "Kiểm tra ${preset.subject}"
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tên bài thi") },
                    placeholder = { Text("VD: Giữa kì 1 Toán 12") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("exam_name_input")
                )

                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Môn thi") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = p1Count,
                        onValueChange = { p1Count = it.filter(Char::isDigit).take(2) },
                        label = { Text("Số câu P.I") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = p1Point,
                        onValueChange = { p1Point = it },
                        label = { Text("Điểm/câu") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = p2Count,
                        onValueChange = { p2Count = it.filter(Char::isDigit).take(1) },
                        label = { Text("Số câu P.II") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = p2MaxPoint,
                        onValueChange = { p2MaxPoint = it },
                        label = { Text("Điểm tối đa") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "P.II lũy tiến (0,1 - 0,25 - 0,5 - 1,0)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Theo quy chế Bộ GD&ĐT 2025",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = p2Progressive,
                        onCheckedChange = { p2Progressive = it }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = p3Count,
                        onValueChange = { p3Count = it.filter(Char::isDigit).take(1) },
                        label = { Text("Số câu P.III") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = p3Point,
                        onValueChange = { p3Point = it },
                        label = { Text("Điểm/câu") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Tổng thang điểm: ${ScoringEngine.formatScoreVi(previewMax)} điểm",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        },
        confirmButton = {
            Button(
                enabled = name.trim().isNotEmpty(),
                onClick = {
                    onCreate(
                        name.trim(),
                        subject.trim(),
                        p1Count.toIntOrNull()?.coerceIn(0, 40) ?: 12,
                        p1Point.replace(',', '.').toDoubleOrNull() ?: 0.25,
                        p2Count.toIntOrNull()?.coerceIn(0, 8) ?: 4,
                        p2MaxPoint.replace(',', '.').toDoubleOrNull() ?: 1.0,
                        p2Progressive,
                        p3Count.toIntOrNull()?.coerceIn(0, 6) ?: 6,
                        p3Point.replace(',', '.').toDoubleOrNull() ?: 0.5,
                        selectedTemplate
                    )
                },
                modifier = Modifier.testTag("confirm_create_exam_button")
            ) {
                Text("Tạo bài thi")
            }
        }
    )
}
