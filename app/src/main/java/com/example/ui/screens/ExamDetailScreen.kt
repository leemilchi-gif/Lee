package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AnswerKeyEntity
import com.example.data.ExamEntity
import com.example.data.JsonCodec
import com.example.data.ScanResultEntity
import com.example.omr.ScoringEngine
import com.example.omr.SheetTemplateType
import com.example.ui.components.ScoreDistributionChart
import com.example.ui.components.TemplateSelectorRow
import com.example.ui.theme.GradeCorrect
import com.example.ui.theme.GradeWarning
import com.example.ui.theme.GradeWrong
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamDetailScreen(
    exam: ExamEntity,
    keys: List<AnswerKeyEntity>,
    scans: List<ScanResultEntity>,
    onBack: () -> Unit,
    onAddKey: () -> Unit,
    onEditKey: (Long) -> Unit,
    onScanKey: () -> Unit,
    onDeleteKey: (AnswerKeyEntity) -> Unit,
    onStartGrading: () -> Unit,
    onOpenScan: (Long) -> Unit,
    onExportCsv: () -> Unit,
    onUpdateExam: (ExamEntity) -> Unit,
    onDeleteExam: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showDeleteExamDialog by remember { mutableStateOf(false) }

    val filteredScans = remember(scans, searchQuery) {
        if (searchQuery.isBlank()) scans
        else {
            val q = searchQuery.trim().lowercase()
            scans.filter {
                it.studentCode.lowercase().contains(q) || it.examCode.lowercase().contains(q)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = exam.name,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${exam.subject} · ${exam.getTemplateType().shortName} · Thang ${ScoringEngine.formatScoreVi(exam.toScoringConfig().maxPossibleScore())} đ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    if (scans.isNotEmpty()) {
                        IconButton(
                            onClick = onExportCsv,
                            modifier = Modifier.testTag("export_csv_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = "Xuất CSV")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (selectedTab != 2) {
                ExtendedFloatingActionButton(
                    onClick = onStartGrading,
                    icon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null) },
                    text = { Text("Quét chấm") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("exam_detail_scan_fab")
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .widthIn(max = 760.dp)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Đáp án (${keys.size})") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Kết quả (${scans.size})") }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Cấu hình") }
                )
            }

            when (selectedTab) {
                0 -> KeysTabContent(
                    exam = exam,
                    keys = keys,
                    onAddKey = onAddKey,
                    onScanKey = onScanKey,
                    onEditKey = onEditKey,
                    onDeleteKey = onDeleteKey
                )

                1 -> ResultsTabContent(
                    scans = scans,
                    filteredScans = filteredScans,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onOpenScan = onOpenScan,
                    onExportCsv = onExportCsv
                )

                2 -> ConfigTabContent(
                    exam = exam,
                    onSave = onUpdateExam,
                    onDeleteRequest = { showDeleteExamDialog = true }
                )
            }
        }
    }

    if (showDeleteExamDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteExamDialog = false },
            title = { Text("Xóa bài thi?") },
            text = { Text("Toàn bộ ${keys.size} đáp án và ${scans.size} kết quả chấm của \"${exam.name}\" sẽ bị xóa vĩnh viễn khỏi máy.") },
            dismissButton = {
                TextButton(onClick = { showDeleteExamDialog = false }) { Text("Hủy") }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteExamDialog = false
                        onDeleteExam()
                    }
                ) { Text("Xóa bài thi") }
            }
        )
    }
}

@Composable
private fun KeysTabContent(
    exam: ExamEntity,
    keys: List<AnswerKeyEntity>,
    onAddKey: () -> Unit,
    onScanKey: () -> Unit,
    onEditKey: (Long) -> Unit,
    onDeleteKey: (AnswerKeyEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAddKey,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_key_manual_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Nhập tay")
                }
                OutlinedButton(
                    onClick = onScanKey,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("scan_key_camera_button")
                ) {
                    Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Quét đáp án")
                }
            }
        }

        if (keys.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Chưa có mã đề đáp án",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Nhập đáp án mã đề 4 số bằng tay hoặc quét trực tiếp từ phiếu đáp án chuẩn do giáo viên đã tô.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(keys, key = { it.id }) { key ->
                val data = remember(key) { key.toAnswerKeyData() }
                val filledP1 = data.p1.take(exam.p1Count).count { it.isNotBlank() }
                val filledP2 = data.p2.take(exam.p2Count * 4).count { it.isNotBlank() }
                val filledP3 = data.p3.take(exam.p3Count).count { it.isNotBlank() }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditKey(key.id) }
                        .testTag("answer_key_card_${key.examCode}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.large
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = key.examCode,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mã đề ${key.examCode}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = buildList {
                                    if (exam.p1Count > 0) add("P.I: $filledP1/${exam.p1Count}")
                                    if (exam.p2Count > 0) add("P.II: $filledP2/${exam.p2Count * 4}")
                                    if (exam.p3Count > 0) add("P.III: $filledP3/${exam.p3Count}")
                                }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onEditKey(key.id) }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Sửa đáp án")
                        }
                        IconButton(onClick = { onDeleteKey(key) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Xóa mã đề",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultsTabContent(
    scans: List<ScanResultEntity>,
    filteredScans: List<ScanResultEntity>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onOpenScan: (Long) -> Unit,
    onExportCsv: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("HH:mm · dd/MM", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (scans.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Chưa có bài chấm nào",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Bấm \"Quét chấm\" bên dưới để đưa camera vào phiếu học sinh và nhận điểm ngay lập tức.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        } else {
            item {
                val avg = scans.map { it.totalScore }.average()
                val highest = scans.maxOf { it.totalScore }
                val lowest = scans.minOf { it.totalScore }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatMiniCard("Điểm TB", ScoringEngine.formatScoreVi(avg), Modifier.weight(1f))
                    StatMiniCard("Cao nhất", ScoringEngine.formatScoreVi(highest), Modifier.weight(1f), GradeCorrect)
                    StatMiniCard("Thấp nhất", ScoringEngine.formatScoreVi(lowest), Modifier.weight(1f), GradeWrong)
                }
            }

            item {
                ScoreDistributionChart(scans = scans)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Tìm SBD hoặc mã đề...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_scans_input")
                    )
                    OutlinedButton(
                        onClick = onExportCsv,
                        modifier = Modifier.height(54.dp)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("CSV")
                    }
                }
            }

            items(filteredScans, key = { it.id }) { scan ->
                val warnings = remember(scan.warningsJson) { JsonCodec.decodeStringList(scan.warningsJson) }
                val ratio = if (scan.maxScore > 0) scan.totalScore / scan.maxScore else 0.0
                val scoreColor = when {
                    ratio >= 0.8 -> GradeCorrect
                    ratio >= 0.5 -> MaterialTheme.colorScheme.primary
                    else -> GradeWrong
                }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenScan(scan.id) }
                        .testTag("scan_item_card_${scan.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.large
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "SBD: ${scan.studentCode.ifBlank { "--------" }}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "Mã ${scan.examCode.ifBlank { "----" }}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "P.I ${ScoringEngine.formatScoreVi(scan.p1Score)} · P.II ${ScoringEngine.formatScoreVi(scan.p2Score)} · P.III ${ScoringEngine.formatScoreVi(scan.p3Score)}  ·  ${dateFmt.format(Date(scan.scannedAt))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (warnings.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = GradeWarning,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = warnings.first(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GradeWarning,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = ScoringEngine.formatScoreVi(scan.totalScore),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = scoreColor
                            )
                            Text(
                                text = "/ ${ScoringEngine.formatScoreVi(scan.maxScore)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMiniCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ConfigTabContent(
    exam: ExamEntity,
    onSave: (ExamEntity) -> Unit,
    onDeleteRequest: () -> Unit
) {
    var name by remember(exam) { mutableStateOf(exam.name) }
    var subject by remember(exam) { mutableStateOf(exam.subject) }
    var selectedTemplate by remember(exam) { mutableStateOf(exam.getTemplateType()) }
    var p1Count by remember(exam) { mutableStateOf(exam.p1Count.toString()) }
    var p1Point by remember(exam) { mutableStateOf(exam.p1Point.toString()) }
    var p2Count by remember(exam) { mutableStateOf(exam.p2Count.toString()) }
    var p2MaxPoint by remember(exam) { mutableStateOf(exam.p2MaxPoint.toString()) }
    var p2Progressive by remember(exam) { mutableStateOf(exam.p2Progressive) }
    var p3Count by remember(exam) { mutableStateOf(exam.p3Count.toString()) }
    var p3Point by remember(exam) { mutableStateOf(exam.p3Point.toString()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Mẫu giấy thi",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TemplateSelectorRow(
                        selected = selectedTemplate,
                        onSelect = { selectedTemplate = it }
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Tên bài thi") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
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
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = p1Point,
                            onValueChange = { p1Point = it },
                            label = { Text("Điểm P.I/câu") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = p2Count,
                            onValueChange = { p2Count = it.filter(Char::isDigit).take(1) },
                            label = { Text("Số câu P.II") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = p2MaxPoint,
                            onValueChange = { p2MaxPoint = it },
                            label = { Text("Max P.II/câu") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "P.II chấm lũy tiến 2025 (0,1/0,25/0,5/1,0)",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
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
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = p3Point,
                            onValueChange = { p3Point = it },
                            label = { Text("Điểm P.III/câu") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        enabled = name.isNotBlank(),
                        onClick = {
                            onSave(
                                exam.copy(
                                    name = name.trim(),
                                    subject = subject.trim(),
                                    p1Count = p1Count.toIntOrNull()?.coerceIn(0, 40) ?: exam.p1Count,
                                    p1Point = p1Point.replace(',', '.').toDoubleOrNull() ?: exam.p1Point,
                                    p2Count = p2Count.toIntOrNull()?.coerceIn(0, 8) ?: exam.p2Count,
                                    p2MaxPoint = p2MaxPoint.replace(',', '.').toDoubleOrNull() ?: exam.p2MaxPoint,
                                    p2Progressive = p2Progressive,
                                    p3Count = p3Count.toIntOrNull()?.coerceIn(0, 6) ?: exam.p3Count,
                                    p3Point = p3Point.replace(',', '.').toDoubleOrNull() ?: exam.p3Point,
                                    templateId = selectedTemplate.id
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Lưu & chấm lại toàn bộ")
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onDeleteRequest,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Xóa bài thi này")
            }
        }
    }
}
