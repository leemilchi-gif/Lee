package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AnswerKeyEntity
import com.example.data.ExamEntity
import com.example.data.JsonCodec
import com.example.data.ScanResultEntity
import com.example.omr.ScoringEngine
import com.example.omr.SheetTemplate
import com.example.ui.theme.GradeCorrect
import com.example.ui.theme.GradeCorrectBg
import com.example.ui.theme.GradeWarning
import com.example.ui.theme.GradeWarningBg
import com.example.ui.theme.GradeWrong
import com.example.ui.theme.GradeWrongBg
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanDetailScreen(
    exam: ExamEntity,
    scan: ScanResultEntity,
    matchedKey: AnswerKeyEntity?,
    onBack: () -> Unit,
    onSaveChanges: (
        studentCode: String,
        examCode: String,
        p1: List<String>,
        p2: List<String>,
        p3: List<String>,
        note: String
    ) -> Unit,
    onDelete: () -> Unit
) {
    var studentCode by remember(scan.id) { mutableStateOf(scan.studentCode) }
    var examCode by remember(scan.id) { mutableStateOf(scan.examCode) }
    var note by remember(scan.id) { mutableStateOf(scan.note) }
    val p1 = remember(scan.id) {
        mutableStateListOf<String>().apply { addAll(JsonCodec.decodeStringList(scan.p1AnsJson, 40)) }
    }
    val p2 = remember(scan.id) {
        mutableStateListOf<String>().apply { addAll(JsonCodec.decodeStringList(scan.p2AnsJson, 32)) }
    }
    val p3 = remember(scan.id) {
        mutableStateListOf<String>().apply { addAll(JsonCodec.decodeStringList(scan.p3AnsJson, 6)) }
    }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val overlayBitmap = remember(scan.overlayImagePath) {
        scan.overlayImagePath?.let { path ->
            val f = File(path)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
        }
    }

    val keyData = remember(matchedKey) {
        matchedKey?.toAnswerKeyData() ?: ScoringEngine.AnswerKeyData(
            examCode = examCode,
            p1 = List(40) { "" },
            p2 = List(32) { "" },
            p3 = List(6) { "" }
        )
    }

    val liveGraded = ScoringEngine.grade(
        config = exam.toScoringConfig(),
        key = keyData,
        scanned = ScoringEngine.ScannedSheetData(
            studentCode = studentCode,
            examCode = examCode,
            p1 = p1.toList(),
            p2 = p2.toList(),
            p3 = p3.toList()
        )
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chi tiết bài chấm") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Xóa bài chấm",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Hero Score Summary
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Tổng điểm",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                    )
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(
                                            text = ScoringEngine.formatScoreVi(liveGraded.totalScore),
                                            style = MaterialTheme.typography.displayLarge.copy(fontFamily = JetBrainsMonoFamily),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = " / ${ScoringEngine.formatScoreVi(liveGraded.maxScore)}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                                            modifier = Modifier.padding(bottom = 6.dp)
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "P.I: ${ScoringEngine.formatScoreVi(liveGraded.p1Score)}đ (${liveGraded.p1Correct}/${exam.p1Count})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "P.II: ${ScoringEngine.formatScoreVi(liveGraded.p2Score)}đ (${liveGraded.p2ItemsCorrect}/${exam.p2Count * 4} ý)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "P.III: ${ScoringEngine.formatScoreVi(liveGraded.p3Score)}đ (${liveGraded.p3Correct}/${exam.p3Count})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }

                            if (liveGraded.warnings.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    color = GradeWarningBg,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Outlined.WarningAmber,
                                            contentDescription = null,
                                            tint = GradeWarning,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = liveGraded.warnings.joinToString("\n"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF78350F)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Editable SBD / Mã đề / Ghi chú
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = studentCode,
                                    onValueChange = { studentCode = it.filter(Char::isDigit).take(8) },
                                    label = { Text("Số báo danh") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1.4f)
                                )
                                OutlinedTextField(
                                    value = examCode,
                                    onValueChange = { examCode = it.filter(Char::isDigit).take(4) },
                                    label = { Text("Mã đề") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = note,
                                onValueChange = { note = it },
                                label = { Text("Ghi chú (tên thí sinh, lớp...)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Annotated Scanned Sheet Preview
                if (overlayBitmap != null) {
                    item {
                        ZoomableOverlayCard(bitmap = overlayBitmap)
                    }
                }

                // Part I breakdown (tappable to correct student answer)
                if (exam.p1Count > 0) {
                    item {
                        Text(
                            text = "Phần I — Chạm ô để sửa đáp án đọc nhầm",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                for (q in 0 until exam.p1Count) {
                                    val detail = liveGraded.p1Details[q]
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Câu ${q + 1}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                                            color = when (detail.status) {
                                                ScoringEngine.ItemStatus.CORRECT -> GradeCorrect
                                                ScoringEngine.ItemStatus.MULTI -> GradeWarning
                                                ScoringEngine.ItemStatus.WRONG -> GradeWrong
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.width(62.dp)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            SheetTemplate.PART1_LABELS.forEach { opt ->
                                                val isStu = p1[q] == opt
                                                val isKey = detail.correctAnswer == opt
                                                val bg = when {
                                                    isStu && isKey -> GradeCorrectBg
                                                    isStu && !isKey -> GradeWrongBg
                                                    !isStu && isKey -> Color.Transparent
                                                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                                                }
                                                val borderColor = when {
                                                    isStu && isKey -> GradeCorrect
                                                    isStu && !isKey -> GradeWrong
                                                    !isStu && isKey -> GradeCorrect
                                                    else -> MaterialTheme.colorScheme.outlineVariant
                                                }
                                                Surface(
                                                    onClick = { p1[q] = if (p1[q] == opt) "" else opt },
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = bg,
                                                    border = BorderStroke(if (isKey || isStu) 1.5.dp else 1.dp, borderColor)
                                                ) {
                                                    Box(
                                                        modifier = Modifier.size(48.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = opt,
                                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                            color = if (isStu && !isKey) GradeWrong else if (isKey) GradeCorrect else MaterialTheme.colorScheme.onSurface
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Part II breakdown
                if (exam.p2Count > 0) {
                    item {
                        Text(
                            text = "Phần II — Đúng / Sai",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (q in 0 until exam.p2Count) {
                                val group = liveGraded.p2Details[q]
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    shape = MaterialTheme.shapes.large
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Câu ${q + 1} (${group.correctCount}/4 ý đúng)",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                text = "+${ScoringEngine.formatScoreVi(group.points)} đ",
                                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        group.items.forEachIndexed { subIdx, sub ->
                                            val flat = q * 4 + subIdx
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "${sub.label}) Đáp án: ${sub.correctAnswer.ifBlank { "-" }}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    listOf("Đ" to "Đúng", "S" to "Sai").forEach { (code, txt) ->
                                                        val isStu = p2[flat] == code
                                                        val isKey = sub.correctAnswer == code
                                                        val bg = when {
                                                            isStu && isKey -> GradeCorrectBg
                                                            isStu && !isKey -> GradeWrongBg
                                                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                                                        }
                                                        val borderColor = when {
                                                            isStu && isKey -> GradeCorrect
                                                            isStu && !isKey -> GradeWrong
                                                            isKey -> GradeCorrect
                                                            else -> MaterialTheme.colorScheme.outlineVariant
                                                        }
                                                        Surface(
                                                            onClick = { p2[flat] = if (p2[flat] == code) "" else code },
                                                            shape = RoundedCornerShape(10.dp),
                                                            color = bg,
                                                            border = BorderStroke(1.2.dp, borderColor)
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .height(48.dp)
                                                                    .widthIn(min = 76.dp)
                                                                    .padding(horizontal = 12.dp),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Text(
                                                                    text = txt,
                                                                    style = MaterialTheme.typography.labelMedium,
                                                                    color = if (isStu && !isKey) GradeWrong else if (isKey) GradeCorrect else MaterialTheme.colorScheme.onSurface
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Part III breakdown
                if (exam.p3Count > 0) {
                    item {
                        Text(
                            text = "Phần III — Trả lời ngắn",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                for (q in 0 until exam.p3Count) {
                                    val detail = liveGraded.p3Details[q]
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Câu ${q + 1}",
                                            style = MaterialTheme.typography.labelLarge,
                                            modifier = Modifier.width(60.dp)
                                        )
                                        OutlinedTextField(
                                            value = p3[q],
                                            onValueChange = { raw ->
                                                p3[q] = raw.replace('.', ',')
                                                    .filter { it.isDigit() || it == '-' || it == ',' }
                                                    .take(5)
                                            },
                                            singleLine = true,
                                            supportingText = {
                                                Text(
                                                    text = "Đáp án: ${detail.correctAnswer.ifBlank { "-" }}",
                                                    color = when (detail.status) {
                                                        ScoringEngine.ItemStatus.CORRECT -> GradeCorrect
                                                        ScoringEngine.ItemStatus.WRONG -> GradeWrong
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (detail.status == ScoringEngine.ItemStatus.CORRECT) {
                                            Icon(Icons.Filled.Check, contentDescription = "Đúng", tint = GradeCorrect)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Save button
                item {
                    Button(
                        onClick = {
                            onSaveChanges(
                                studentCode,
                                examCode.padStart(4, '0').takeLast(4),
                                p1.toList(),
                                p2.toList(),
                                p3.toList(),
                                note.trim()
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("save_scan_corrections_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Lưu chỉnh sửa (${ScoringEngine.formatScoreVi(liveGraded.totalScore)} điểm)")
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Xóa bài chấm?") },
            text = { Text("Bạn có chắc muốn xóa bài của SBD ${scan.studentCode.ifBlank { "--------" }}?") },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Hủy") }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    }
                ) { Text("Xóa") }
            }
        )
    }
}

@Composable
private fun ZoomableOverlayCard(bitmap: android.graphics.Bitmap) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Ảnh phiếu đã chấm (chụm 2 ngón phóng to)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio((bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()).coerceIn(0.4f, 2f))
                    .clip(MaterialTheme.shapes.medium)
                    .background(Color.White)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = (scale * zoom).coerceIn(1f, 3.5f)
                            scale = next
                            offset = if (next > 1f) {
                                Offset(
                                    (offset.x + pan.x).coerceIn(-350f, 350f),
                                    (offset.y + pan.y).coerceIn(-500f, 500f)
                                )
                            } else Offset.Zero
                        }
                    }
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Phiếu trả lời đã được đánh dấu đúng sai",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )
                )
            }
        }
    }
}
