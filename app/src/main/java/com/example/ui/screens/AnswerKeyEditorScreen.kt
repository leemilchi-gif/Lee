package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.AnswerKeyEntity
import com.example.data.ExamEntity
import com.example.omr.ScoringEngine
import com.example.omr.SheetTemplate
import com.example.ui.theme.JetBrainsMonoFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnswerKeyEditorScreen(
    exam: ExamEntity,
    existingKey: AnswerKeyEntity?,
    prefillFromScan: ScoringEngine.ScannedSheetData?,
    onBack: () -> Unit,
    onSave: (examCode: String, p1: List<String>, p2: List<String>, p3: List<String>) -> Unit
) {
    var examCode by remember {
        mutableStateOf(
            existingKey?.examCode
                ?: prefillFromScan?.examCode?.filter(Char::isDigit)?.take(4)
                ?: "0101"
        )
    }
    val p1 = remember { mutableStateListOf<String>().apply { addAll(List(40) { "" }) } }
    val p2 = remember { mutableStateListOf<String>().apply { addAll(List(32) { "" }) } }
    val p3 = remember { mutableStateListOf<String>().apply { addAll(List(6) { "" }) } }

    LaunchedEffect(existingKey, prefillFromScan) {
        if (existingKey != null) {
            val data = existingKey.toAnswerKeyData()
            examCode = existingKey.examCode
            for (i in 0 until 40) p1[i] = data.p1.getOrElse(i) { "" }.takeIf { it != "?" } ?: ""
            for (i in 0 until 32) p2[i] = data.p2.getOrElse(i) { "" }.takeIf { it != "?" } ?: ""
            for (i in 0 until 6) p3[i] = data.p3.getOrElse(i) { "" }.replace("?", "")
        } else if (prefillFromScan != null) {
            val digits = prefillFromScan.examCode.filter(Char::isDigit).take(4)
            if (digits.isNotEmpty()) examCode = digits
            for (i in 0 until 40) p1[i] = prefillFromScan.p1.getOrElse(i) { "" }.takeIf { it != "?" } ?: ""
            for (i in 0 until 32) p2[i] = prefillFromScan.p2.getOrElse(i) { "" }.takeIf { it != "?" } ?: ""
            for (i in 0 until 6) p3[i] = prefillFromScan.p3.getOrElse(i) { "" }.replace("?", "")
        }
    }

    val availableTabs = remember(exam) {
        buildList {
            if (exam.p1Count > 0) add(0 to "Phần I (${exam.p1Count})")
            if (exam.p2Count > 0) add(1 to "Phần II (${exam.p2Count})")
            if (exam.p3Count > 0) add(2 to "Phần III (${exam.p3Count})")
        }.ifEmpty { listOf(0 to "Phần I") }
    }
    var selectedTabIdx by remember { mutableIntStateOf(0) }
    val currentPartId = availableTabs.getOrElse(selectedTabIdx) { availableTabs.first() }.first

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (existingKey != null) "Sửa đáp án" else "Nhập đáp án mới",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .navigationBarPaddingSafe(),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        enabled = examCode.filter(Char::isDigit).isNotEmpty(),
                        onClick = {
                            onSave(
                                examCode.filter(Char::isDigit).padStart(4, '0').takeLast(4),
                                p1.toList(),
                                p2.toList(),
                                p3.toList()
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .height(50.dp)
                            .testTag("save_answer_key_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Lưu đáp án mã ${examCode.filter(Char::isDigit).padStart(4, '0').takeLast(4)}")
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .widthIn(max = 720.dp)
        ) {
            if (prefillFromScan != null && existingKey == null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Đã nhận diện từ phiếu đáp án! Vui lòng rà soát nhanh trước khi bấm Lưu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = examCode,
                onValueChange = { examCode = it.filter(Char::isDigit).take(4) },
                label = { Text("Mã đề thi (4 chữ số)") },
                placeholder = { Text("VD: 0101") },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("answer_key_code_input")
            )

            if (availableTabs.size > 1) {
                PrimaryTabRow(selectedTabIndex = selectedTabIdx) {
                    availableTabs.forEachIndexed { idx, (_, title) ->
                        Tab(
                            selected = selectedTabIdx == idx,
                            onClick = { selectedTabIdx = idx },
                            text = { Text(title, maxLines = 1) }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (currentPartId) {
                    0 -> {
                        items(exam.p1Count) { qIdx ->
                            Part1KeyRow(
                                number = qIdx + 1,
                                selected = p1[qIdx],
                                onSelect = { choice -> p1[qIdx] = if (p1[qIdx] == choice) "" else choice }
                            )
                        }
                    }

                    1 -> {
                        items(exam.p2Count) { qIdx ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = MaterialTheme.shapes.large,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Câu ${qIdx + 1}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    SheetTemplate.PART2_SUB_LABELS.forEachIndexed { subIdx, subLabel ->
                                        val flatIdx = qIdx * 4 + subIdx
                                        Part2KeySubRow(
                                            label = "$subLabel)",
                                            selected = p2[flatIdx],
                                            onSelect = { choice ->
                                                p2[flatIdx] = if (p2[flatIdx] == choice) "" else choice
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        items(exam.p3Count) { qIdx ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = MaterialTheme.shapes.large,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Câu ${qIdx + 1}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        modifier = Modifier.width(68.dp)
                                    )
                                    OutlinedTextField(
                                        value = p3[qIdx],
                                        onValueChange = { raw ->
                                            val cleaned = raw.replace('.', ',')
                                                .filter { it.isDigit() || it == '-' || it == ',' }
                                                .take(5)
                                            p3[qIdx] = cleaned
                                        },
                                        placeholder = { Text("VD: -1,5 hoặc 12") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("p3_key_input_$qIdx")
                                    )
                                }
                            }
                        }
                        item {
                            Text(
                                text = "Mẹo: Tối đa 4 ký tự tô trên phiếu (gồm dấu '-' ở cột 1, dấu ',' ở cột 2 hoặc 3). Hỗ trợ nhập nhanh bằng dấu phẩy hoặc chấm.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Part1KeyRow(
    number: Int,
    selected: String,
    onSelect: (String) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Câu $number",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                modifier = Modifier.width(68.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetTemplate.PART1_LABELS.forEach { opt ->
                    val active = selected.equals(opt, ignoreCase = true)
                    Surface(
                        onClick = { onSelect(opt) },
                        shape = CircleShape,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.testTag("p1_q${number}_$opt")
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .width(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = opt,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Part2KeySubRow(
    label: String,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold
            ),
            modifier = Modifier.width(42.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Đ" to "Đúng", "S" to "Sai").forEach { (code, text) ->
                val active = selected == code
                Surface(
                    onClick = { onSelect(code) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .widthIn(min = 92.dp)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.navigationBarPaddingSafe(): Modifier = this.navigationBarsPadding()
