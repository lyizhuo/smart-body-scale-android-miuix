package com.example.dianzicheng.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import com.example.dianzicheng.data.local.AppLogger
import com.example.dianzicheng.domain.BodyAlgorithmType
import com.example.dianzicheng.domain.ScaleModel
import com.example.dianzicheng.domain.FamilyMember
import com.example.dianzicheng.domain.Sex
import com.example.dianzicheng.ui.components.HyperCard
import com.example.dianzicheng.ui.components.HyperEmptyState
import com.example.dianzicheng.ui.components.HyperIconButton
import com.example.dianzicheng.ui.components.GlassSelectRow
import com.example.dianzicheng.ui.components.LocalPageBackdrop
import com.example.dianzicheng.ui.components.HyperPageHeader
import com.example.dianzicheng.ui.components.HyperPill
import com.example.dianzicheng.ui.components.HyperSectionTitle
import com.example.dianzicheng.ui.theme.hyperPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.graphics.BitmapFactory
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「我的」页面：成员管理、数据同步、云端备份与应用设置。
 * 全部使用 Miuix 组件与澎湃 OS 4 卡片分组样式。
 */
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    modifier: Modifier = Modifier,
    onNavigateToPairing: () -> Unit = {}
) {
    val context = LocalContext.current
    val members by viewModel.members.collectAsState()
    val healthConnectEnabled by viewModel.healthConnectEnabled.collectAsState()
    val webdavUrl by viewModel.webdavUrl.collectAsState()
    val webdavUsername by viewModel.webdavUsername.collectAsState()
    val webdavPassword by viewModel.webdavPassword.collectAsState()
    val lastBackupTime by viewModel.lastBackupTime.collectAsState()
    val isOperating by viewModel.isOperating.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val syncProgress by viewModel.syncProgress.collectAsState()
    val logEntries by viewModel.logEntries.collectAsState()
    val pairedMac by viewModel.pairedMac.collectAsState()
    val pairedDeviceName by viewModel.pairedDeviceName.collectAsState()
    val selectedBodyAlgorithm by viewModel.selectedBodyAlgorithm.collectAsState()
    val selectedScaleModel by viewModel.selectedScaleModel.collectAsState()

    val zeppLifeSyncEnabled by viewModel.zeppLifeSyncEnabled.collectAsState()
    val zeppLifeAccount by viewModel.zeppLifeAccount.collectAsState()
    val zeppLifePassword by viewModel.zeppLifePassword.collectAsState()
    val zeppLifeAppToken by viewModel.zeppLifeAppToken.collectAsState()
    val zeppLifeUserId by viewModel.zeppLifeUserId.collectAsState()

    val miHealthSyncEnabled by viewModel.miHealthSyncEnabled.collectAsState()
    val miHealthUserId by viewModel.miHealthUserId.collectAsState()
    val miHealthServiceToken by viewModel.miHealthServiceToken.collectAsState()
    val miHealthQrImage by viewModel.miHealthQrImage.collectAsState()
    val miHealthQrBusy by viewModel.miHealthQrBusy.collectAsState()
    val miHealthQrStatus by viewModel.miHealthQrStatus.collectAsState()

    val coroutineScope = rememberCoroutineScope()
    var pendingBatchSyncAfterPermission by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.isNotEmpty()) {
            Toast.makeText(context, "已获得系统健康权限", Toast.LENGTH_SHORT).show()
            if (pendingBatchSyncAfterPermission) {
                pendingBatchSyncAfterPermission = false
                viewModel.batchSyncToHealthConnect()
            }
        } else {
            pendingBatchSyncAfterPermission = false
            Toast.makeText(context, "未获得健康读写权限", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            viewModel.clearStatusMessage()
        }
    }

    ProfileContent(
        members = members,
        onAddMember = { name, sex, height, birth, weight -> viewModel.addMember(name, sex, height, birth, weight) },
        onDeleteMember = { viewModel.deleteMember(it) },
        onUpdateMember = { viewModel.updateMember(it) },
        onRecalculateHistory = { viewModel.recalculateAllHistory() },
        onResetPairing = { viewModel.resetPairing() },
        onNavigateToPairing = onNavigateToPairing,
        pairedMac = pairedMac,
        pairedDeviceName = pairedDeviceName,
        selectedBodyAlgorithm = selectedBodyAlgorithm,
        onSelectBodyAlgorithm = { viewModel.selectBodyAlgorithm(it) },
        selectedScaleModel = selectedScaleModel,
        onSelectScaleModel = { viewModel.selectScaleModel(it) },
        healthConnectEnabled = healthConnectEnabled,
        onToggleHealthConnect = { enabled ->
            viewModel.setHealthConnectEnabled(enabled)
            if (enabled && viewModel.isHealthConnectAvailable()) {
                permissionLauncher.launch(
                    com.example.dianzicheng.data.health.HealthConnectManager.ALL_PERMISSIONS
                )
            }
        },
        onRequestHealthConnectPermissions = {
            if (viewModel.isHealthConnectAvailable()) {
                permissionLauncher.launch(
                    com.example.dianzicheng.data.health.HealthConnectManager.ALL_PERMISSIONS
                )
            } else {
                Toast.makeText(context, "当前设备不支持或未安装 Health Connect", Toast.LENGTH_SHORT).show()
            }
        },
        onBatchSyncToHealthConnect = {
            coroutineScope.launch {
                if (viewModel.isHealthConnectAvailable() && !viewModel.hasAllHealthConnectWritePermissions()) {
                    pendingBatchSyncAfterPermission = true
                    permissionLauncher.launch(
                        com.example.dianzicheng.data.health.HealthConnectManager.ALL_PERMISSIONS
                    )
                } else {
                    viewModel.batchSyncToHealthConnect()
                }
            }
        },
        syncProgress = syncProgress,
        zeppLifeSyncEnabled = zeppLifeSyncEnabled,
        onToggleZeppLifeSync = { viewModel.toggleZeppLifeSync(it) },
        zeppLifeAccount = zeppLifeAccount,
        zeppLifePassword = zeppLifePassword,
        zeppLifeAppToken = zeppLifeAppToken,
        zeppLifeUserId = zeppLifeUserId,
        onSaveZeppLifeConfig = { acc, pass, token, uid ->
            viewModel.saveZeppLifeConfig(acc, pass, token, uid)
        },
        onTestZeppLifeConnection = { acc, pass, token, uid, onResult ->
            viewModel.testZeppLifeConnection(acc, pass, token, uid, onResult)
        },
        onSyncLatestToZeppLife = { viewModel.syncLatestToZeppLife() },
        miHealthSyncEnabled = miHealthSyncEnabled,
        onToggleMiHealthSync = { viewModel.toggleMiHealthSync(it) },
        miHealthUserId = miHealthUserId,
        miHealthLoggedIn = miHealthServiceToken.isNotBlank(),
        miHealthQrImage = miHealthQrImage,
        miHealthQrBusy = miHealthQrBusy,
        miHealthQrStatus = miHealthQrStatus,
        onStartMiHealthQrLogin = { viewModel.startMiHealthQrLogin() },
        onCancelMiHealthQrLogin = { viewModel.cancelMiHealthQrLogin() },
        onLogoutMiHealth = { viewModel.logoutMiHealth() },
        onTestMiHealthConnection = { onResult -> viewModel.testMiHealthConnection(onResult) },
        onSyncLatestToMiHealth = { viewModel.syncLatestToMiHealth() },
        onBatchSyncToMiHealth = { viewModel.batchSyncToMiHealth() },
        webdavUrl = webdavUrl,
        webdavUsername = webdavUsername,
        webdavPassword = webdavPassword,
        lastBackupTime = lastBackupTime,
        onSaveWebdavConfig = { url, user, pass -> viewModel.saveWebdavConfig(url, user, pass) },
        onTestWebdavConnection = { url, user, pass -> viewModel.testWebdavConnection(url, user, pass) },
        onBackupData = { viewModel.backupData() },
        onRestoreData = { viewModel.restoreData() },
        isOperating = isOperating,
        logEntries = logEntries,
        onClearLogs = { viewModel.clearLogs() },
        onShareLogs = {
            val text = viewModel.exportLogsText()
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra(Intent.EXTRA_SUBJECT, "AppLog")
            }
            context.startActivity(Intent.createChooser(intent, "分享日志"))
        },
        modifier = modifier
    )
}

@Composable
fun ProfileContent(
    members: List<FamilyMember>,
    onAddMember: (String, Sex, Double, Long, Double) -> Unit,
    onDeleteMember: (FamilyMember) -> Unit,
    onUpdateMember: (FamilyMember) -> Unit = {},
    onRecalculateHistory: () -> Unit = {},
    onResetPairing: () -> Unit,
    onNavigateToPairing: () -> Unit = onResetPairing,
    pairedMac: String? = null,
    pairedDeviceName: String? = null,
    selectedBodyAlgorithm: BodyAlgorithmType = BodyAlgorithmType.COMMERCIAL,
    onSelectBodyAlgorithm: (BodyAlgorithmType) -> Unit = {},
    selectedScaleModel: ScaleModel = ScaleModel.AUTO,
    onSelectScaleModel: (ScaleModel) -> Unit = {},
    healthConnectEnabled: Boolean = false,
    onToggleHealthConnect: (Boolean) -> Unit = {},
    onRequestHealthConnectPermissions: () -> Unit = {},
    onBatchSyncToHealthConnect: () -> Unit = {},
    onOpenMiHealth: () -> Unit = {},
    onOpenHealthConnectSettings: () -> Unit = {},
    syncProgress: String? = null,
    isMiHealthInstalled: Boolean = false,
    zeppLifeSyncEnabled: Boolean = false,
    onToggleZeppLifeSync: (Boolean) -> Unit = {},
    zeppLifeAccount: String = "",
    zeppLifePassword: String = "",
    zeppLifeAppToken: String = "",
    zeppLifeUserId: String = "",
    onSaveZeppLifeConfig: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onTestZeppLifeConnection: (String, String, String, String, (Boolean, String) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onSyncLatestToZeppLife: () -> Unit = {},
    miHealthSyncEnabled: Boolean = false,
    onToggleMiHealthSync: (Boolean) -> Unit = {},
    miHealthUserId: String = "",
    miHealthLoggedIn: Boolean = false,
    miHealthQrImage: ByteArray? = null,
    miHealthQrBusy: Boolean = false,
    miHealthQrStatus: String? = null,
    onStartMiHealthQrLogin: () -> Unit = {},
    onCancelMiHealthQrLogin: () -> Unit = {},
    onLogoutMiHealth: () -> Unit = {},
    onTestMiHealthConnection: ((Boolean, String) -> Unit) -> Unit = {},
    onSyncLatestToMiHealth: () -> Unit = {},
    onBatchSyncToMiHealth: () -> Unit = {},
    webdavUrl: String = "",
    webdavUsername: String = "",
    webdavPassword: String = "",
    lastBackupTime: Long = 0L,
    onSaveWebdavConfig: (String, String, String) -> Unit = { _, _, _ -> },
    onTestWebdavConnection: (String, String, String) -> Unit = { _, _, _ -> },
    onBackupData: () -> Unit = {},
    onRestoreData: () -> Unit = {},
    isOperating: Boolean = false,
    logEntries: List<AppLogger.LogEntry> = emptyList(),
    onClearLogs: () -> Unit = {},
    onShareLogs: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = hyperPalette

    var showAddDialog by remember { mutableStateOf(false) }
    var showWebdavDialog by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }
    var showUnpairConfirmDialog by remember { mutableStateOf(false) }
    var showScaleModelDialog by remember { mutableStateOf(false) }
    var showRecalcConfirm by remember { mutableStateOf(false) }
    var showZeppDialog by remember { mutableStateOf(false) }
    var showMiHealthDialog by remember { mutableStateOf(false) }
    var showHealthConnectDialog by remember { mutableStateOf(false) }
    var memberToDelete by remember { mutableStateOf<FamilyMember?>(null) }
    var memberToEdit by remember { mutableStateOf<FamilyMember?>(null) }

    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    Column(modifier = modifier.fillMaxSize()) {
        HyperPageHeader(
            title = "我的",
            subtitle = "${members.size} 位家庭成员 · 全部数据保存在本机",
            modifier = Modifier.statusBarsPadding(),
            actions = {
                HyperIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "添加成员",
                    onClick = { showAddDialog = true }
                )
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 128.dp)
        ) {
            // 成员
            HyperSectionTitle(text = "成员管理")
            if (members.isEmpty()) {
                HyperCard(modifier = Modifier.fillMaxWidth()) {
                    HyperEmptyState(
                        title = "暂无成员",
                        description = "点击右上角 + 添加家庭成员",
                        icon = Icons.Rounded.Person
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    members.forEach { member ->
                        MemberCard(
                            member = member,
                            onEdit = { memberToEdit = member },
                            onDelete = { memberToDelete = member }
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // 数据同步
            HyperSectionTitle(text = "数据同步")
            HyperCard(
                modifier = Modifier.fillMaxWidth(),
                // 不给卡片加纵向内边距：行自身的内边距已经留白，
                // 再加一层会让首/末行的按压底色缩在中间，卡片上下各留一条白边
                contentPadding = PaddingValues(0.dp)
            ) {
                Column {
                    SettingRow(
                        icon = Icons.Rounded.Favorite,
                        accent = palette.accentRed,
                        title = "系统健康 (Health Connect)",
                        summary = if (healthConnectEnabled) "自动同步已开启" else "未开启自动同步",
                        onClick = { showHealthConnectDialog = true }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.CloudSync,
                        accent = palette.accentCyan,
                        title = "Zepp Life 云同步",
                        summary = when {
                            zeppLifeSyncEnabled -> "云端同步已开启"
                            zeppLifeAppToken.isNotBlank() || zeppLifeAccount.isNotBlank() -> "已配置（未开启）"
                            else -> "未配置"
                        },
                        onClick = { showZeppDialog = true }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.Favorite,
                        accent = palette.accentOrange,
                        title = "小米健康云同步",
                        summary = when {
                            miHealthSyncEnabled && miHealthLoggedIn -> "已登录并开启自动同步"
                            miHealthLoggedIn -> "已登录（未开启）"
                            else -> "未登录"
                        },
                        onClick = { showMiHealthDialog = true }
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // WebDAV
            HyperSectionTitle(text = "WebDAV 云端备份")
            HyperCard(
                modifier = Modifier.fillMaxWidth(),
                // 不给卡片加纵向内边距：行自身的内边距已经留白，
                // 再加一层会让首/末行的按压底色缩在中间，卡片上下各留一条白边
                contentPadding = PaddingValues(0.dp)
            ) {
                Column {
                    SettingRow(
                        icon = Icons.Rounded.Cloud,
                        accent = palette.accentBlue,
                        title = "服务器配置",
                        summary = if (webdavUrl.isBlank()) "未配置" else webdavUrl,
                        onClick = { showWebdavDialog = true }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.CloudUpload,
                        accent = palette.accentGreen,
                        title = "立即备份",
                        summary = if (lastBackupTime > 0) "上次：${dateFormat.format(Date(lastBackupTime))}" else "从未备份",
                        loading = isOperating,
                        onClick = onBackupData
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.CloudDownload,
                        accent = palette.accentPurple,
                        title = "从云端恢复",
                        summary = "覆盖本机数据前会二次确认",
                        loading = isOperating,
                        onClick = onRestoreData
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // 应用设置
            HyperSectionTitle(text = "应用设置")
            HyperCard(
                modifier = Modifier.fillMaxWidth(),
                // 不给卡片加纵向内边距：行自身的内边距已经留白，
                // 再加一层会让首/末行的按压底色缩在中间，卡片上下各留一条白边
                contentPadding = PaddingValues(0.dp)
            ) {
                Column {
                    SettingRow(
                        icon = Icons.Rounded.Bluetooth,
                        accent = palette.accentBlue,
                        title = if (pairedMac.isNullOrEmpty()) "绑定体脂秤" else "已记住体脂秤",
                        summary = if (pairedMac.isNullOrEmpty()) "未绑定设备"
                        else "${pairedDeviceName ?: "体脂秤"} · 点击解绑",
                        onClick = {
                            if (pairedMac.isNullOrEmpty()) onNavigateToPairing()
                            else showUnpairConfirmDialog = true
                        }
                    )
                    SettingDivider()
                    // 多设备支持：手动指定品牌/协议，自动识别认错时用
                    SettingRow(
                        icon = Icons.Rounded.Badge,
                        accent = palette.accentBlue,
                        title = "体脂秤型号与品牌",
                        summary = selectedScaleModel.displayName,
                        onClick = { showScaleModelDialog = true }
                    )
                    SettingDivider()
                    // OS4 玻璃下拉：点行即在原位展开选项面板，选中后行尾数值同步
                    GlassSelectRow(
                        title = "体成分计算算法",
                        items = BodyAlgorithmType.entries.map { it.displayName },
                        selectedIndex = BodyAlgorithmType.entries.indexOf(selectedBodyAlgorithm),
                        onSelected = { onSelectBodyAlgorithm(BodyAlgorithmType.entries[it]) },
                        backdrop = LocalPageBackdrop.current,
                        summary = selectedBodyAlgorithm.subtitle,
                        // 行尾不再重复当前算法：标题过长会被挤成两行，副标题已说明
                        showValue = false,
                        maxHeight = 360.dp,
                        startAction = {
                            Box(
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(palette.accentPurple.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Calculate,
                                    contentDescription = null,
                                    tint = palette.accentPurple,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.Refresh,
                        accent = palette.accentOrange,
                        title = "重算历史记录",
                        summary = "按最新资料与算法重算历史指标",
                        loading = isOperating,
                        onClick = { showRecalcConfirm = true }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.Info,
                        accent = palette.accentBlue,
                        title = "运行日志",
                        summary = "排查蓝牙连接、同步问题",
                        onClick = { showLogDialog = true }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        accent = palette.accentCyan,
                        title = "关于软件",
                        summary = "版本 2.3.0 · 查看开源项目",
                        onClick = {
                            try {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                                        "https://github.com/YUYEYU1412/smart-body-scale-android-miuix"
                                    ))
                                )
                            } catch (_: Exception) {
                                Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onLongClick = { showLogDialog = true }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = "体脂秤数据仅存储在本机，WebDAV / Zepp Life 同步需手动开启",
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }

    // ── 弹窗 ──────────────────────────────────────────────────────────────
    if (showLogDialog) {
        LogViewerDialog(
            entries = logEntries,
            onDismiss = { showLogDialog = false },
            onClear = onClearLogs,
            onShare = onShareLogs
        )
    }

    if (showAddDialog) {
        AddMemberDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, sex, height, birth, weight ->
                onAddMember(name, sex, height, birth, weight)
                showAddDialog = false
            }
        )
    }

    memberToEdit?.let { target ->
        AddMemberDialog(
            initial = target,
            onDismiss = { memberToEdit = null },
            onConfirm = { name, sex, height, birth, _ ->
                onUpdateMember(target.copy(name = name, sex = sex, heightCm = height, birthDateEpochMs = birth))
                memberToEdit = null
            }
        )
    }

    if (showRecalcConfirm) {
        ConfirmDialog(
            title = "重算历史记录",
            summary = "将按「${selectedBodyAlgorithm.displayName}」和各成员当前的性别、身高、年龄重算全部历史体成分指标。" +
                "原始体重、阻抗与称重时间不会改变。",
            confirmText = "开始重算",
            onConfirm = {
                onRecalculateHistory()
                showRecalcConfirm = false
            },
            onDismiss = { showRecalcConfirm = false }
        )
    }

    memberToDelete?.let { target ->
        ConfirmDialog(
            title = "确认删除成员",
            summary = "确定要删除成员「${target.name}」吗？删除后该成员的历史测量记录将保留，但不再关联到此成员。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                onDeleteMember(target)
                memberToDelete = null
            },
            onDismiss = { memberToDelete = null }
        )
    }

    if (showUnpairConfirmDialog) {
        ConfirmDialog(
            title = "解除设备绑定？",
            summary = "确定要解除与「${pairedDeviceName ?: pairedMac}」的绑定吗？解除后将暂停自动连接，直到重新绑定设备。",
            confirmText = "解除绑定",
            destructive = true,
            onConfirm = {
                showUnpairConfirmDialog = false
                onResetPairing()
            },
            onDismiss = { showUnpairConfirmDialog = false }
        )
    }

    if (showWebdavDialog) {
        WebDavConfigDialog(
            initialUrl = webdavUrl,
            initialUsername = webdavUsername,
            initialPassword = webdavPassword,
            onDismiss = { showWebdavDialog = false },
            onSave = { url, user, pass ->
                onSaveWebdavConfig(url, user, pass)
                showWebdavDialog = false
            },
            onTest = { url, user, pass -> onTestWebdavConnection(url, user, pass) },
            isOperating = isOperating
        )
    }

    if (showHealthConnectDialog) {
        HealthConnectSyncDialog(
            enabled = healthConnectEnabled,
            onToggleEnabled = onToggleHealthConnect,
            onRequestPermissions = onRequestHealthConnectPermissions,
            onBatchSync = onBatchSyncToHealthConnect,
            syncProgress = syncProgress,
            onDismiss = { showHealthConnectDialog = false }
        )
    }

    if (showScaleModelDialog) {
        SelectScaleModelDialog(
            currentModel = selectedScaleModel,
            onModelSelected = onSelectScaleModel,
            onDismiss = { showScaleModelDialog = false }
        )
    }

    if (showMiHealthDialog) {
        MiHealthConfigDialog(
            syncEnabled = miHealthSyncEnabled,
            onToggleSync = onToggleMiHealthSync,
            loggedIn = miHealthLoggedIn,
            userId = miHealthUserId,
            qrImage = miHealthQrImage,
            qrBusy = miHealthQrBusy,
            qrStatus = miHealthQrStatus,
            onStartQrLogin = onStartMiHealthQrLogin,
            onCancelQrLogin = onCancelMiHealthQrLogin,
            onLogout = onLogoutMiHealth,
            onTest = onTestMiHealthConnection,
            onSyncLatest = onSyncLatestToMiHealth,
            onBatchSync = onBatchSyncToMiHealth,
            syncProgress = syncProgress,
            isOperating = isOperating,
            onDismiss = { showMiHealthDialog = false }
        )
    }

    if (showZeppDialog) {
        ZeppLifeConfigDialog(
            syncEnabled = zeppLifeSyncEnabled,
            onToggleSync = onToggleZeppLifeSync,
            onSyncLatest = onSyncLatestToZeppLife,
            initialAccount = zeppLifeAccount,
            initialPassword = zeppLifePassword,
            initialToken = zeppLifeAppToken,
            initialUserId = zeppLifeUserId,
            onDismiss = { showZeppDialog = false },
            onSave = { acc, pass, token, uid ->
                onSaveZeppLifeConfig(acc, pass, token, uid)
                showZeppDialog = false
            },
            onTest = { acc, pass, token, uid, onResult ->
                onTestZeppLifeConnection(acc, pass, token, uid, onResult)
            },
            isOperating = isOperating
        )
    }

}

/** 设置项行。 */
@Composable
fun SettingRow(
    icon: ImageVector,
    title: String,
    summary: String? = null,
    onClick: () -> Unit,
    accent: Color = MiuixTheme.colorScheme.primary,
    loading: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    BasicComponent(
        title = title,
        summary = summary,
        startAction = {
            Box(
                modifier = Modifier
                    .padding(end = 12.dp)
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                if (loading) {
                    LoadingRing(color = accent, size = 16.dp)
                } else {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
            }
        },
        endActions = {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceContainerVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp)
            )
        },
        onClick = { if (!loading) onClick() },
        enabled = !loading
    )
}

@Composable
private fun SettingDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 62.dp, end = 16.dp)
            .height(1.dp)
            .background(MiuixTheme.colorScheme.dividerLine)
    )
}

/** 简易旋转 Loading 环。 */
@Composable
fun LoadingRing(color: Color, size: androidx.compose.ui.unit.Dp = 18.dp) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "loading")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(900),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        ),
        label = "angle"
    )
    androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
        drawArc(
            color = color.copy(alpha = 0.18f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4.dp.toPx())
        )
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 110f,
            useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 2.4.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        )
    }
}

/** 成员卡片。 */
@Composable
fun MemberCard(member: FamilyMember, onEdit: () -> Unit = {}, onDelete: () -> Unit) {
    val palette = hyperPalette
    val accent = if (member.sex == Sex.MALE) palette.accentBlue else palette.accentPurple
    HyperCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Person, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = member.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                    Spacer(Modifier.width(6.dp))
                    HyperPill(
                        text = if (member.sex == Sex.MALE) "男" else "女",
                        contentColor = accent,
                        containerColor = accent.copy(alpha = 0.12f),
                        fontSize = 10f
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${member.heightCm.toInt()} cm · " +
                        "${com.example.dianzicheng.domain.BodyAlgorithm.ageAt(member.birthDateEpochMs)} 岁" +
                        if (member.referenceWeightKg > 0) " · 参考 ${String.format(Locale.getDefault(), "%.1f", member.referenceWeightKg)} kg" else "",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                )
            }
            HyperIconButton(
                icon = Icons.Rounded.Edit,
                contentDescription = "编辑",
                size = 34.dp,
                iconSize = 17.dp,
                tint = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                background = palette.trackBackground,
                onClick = onEdit
            )
            Spacer(Modifier.width(8.dp))
            HyperIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "删除",
                size = 34.dp,
                iconSize = 17.dp,
                tint = palette.accentRed,
                background = palette.accentRed.copy(alpha = 0.10f),
                onClick = onDelete
            )
        }
    }
}

/** 通用确认弹窗。 */
@Composable
fun ConfirmDialog(
    title: String,
    summary: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false
) {
    val palette = hyperPalette
    OverlayDialog(
        show = true,
        title = title,
        summary = summary,
        onDismissRequest = onDismiss,
        surface = {
            Modifier
                .squircleSurface(color = MiuixTheme.colorScheme.background, cornerRadius = cornerRadius)
                .squircleBorder(width = 1.dp, color = MiuixTheme.colorScheme.outline, cornerRadius = cornerRadius)
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
            ) {
                Text("取消", fontSize = 16.sp)
            }
            Button(
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(color = palette.accentRed, contentColor = Color.White)
                } else {
                    ButtonDefaults.buttonColorsPrimary()
                }
            ) {
                Text(confirmText, fontSize = 16.sp)
            }
        }
    }
}

/** 添加 / 编辑成员。 */
@Composable
fun AddMemberDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Sex, Double, Long, Double) -> Unit,
    initial: FamilyMember? = null
) {
    val initialAge = remember(initial) {
        initial?.let { com.example.dianzicheng.domain.BodyAlgorithm.ageAt(it.birthDateEpochMs) } ?: 25
    }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var sex by remember { mutableStateOf(initial?.sex ?: Sex.MALE) }
    var height by remember {
        mutableStateOf(
            initial?.heightCm?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: "170"
        )
    }
    var age by remember { mutableStateOf(initialAge.toString()) }

    OverlayDialog(
        show = true,
        title = if (initial == null) "添加新成员" else "编辑成员",
        summary = "身高、年龄与性别会用于体脂率等指标计算",
        onDismissRequest = onDismiss,
        surface = {
            Modifier
                .squircleSurface(color = MiuixTheme.colorScheme.background, cornerRadius = cornerRadius)
                .squircleBorder(width = 1.dp, color = MiuixTheme.colorScheme.outline, cornerRadius = cornerRadius)
        }
    ) {
        Column {
            TextField(
                value = name,
                onValueChange = { name = it },
                label = "姓名",
                singleLine = true,
                modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                SexChip("男生", sex == Sex.MALE, Modifier.weight(1f)) { sex = Sex.MALE }
                SexChip("女生", sex == Sex.FEMALE, Modifier.weight(1f)) { sex = Sex.FEMALE }
            }
            Spacer(Modifier.height(10.dp))
            Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                TextField(
                    value = height,
                    onValueChange = { input -> height = input.filter { it.isDigit() || it == '.' } },
                    label = "身高 (cm)",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).weight(1f)
                )
                TextField(
                    value = age,
                    onValueChange = { input -> age = input.filter { it.isDigit() }.take(3) },
                    label = "年龄 (岁)",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).weight(1f)
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
                ) {
                    Text("取消", fontSize = 16.sp)
                }
                Button(
                    onClick = {
                        val finalName = if (name.isBlank()) "新成员" else name.trim()
                        val ageInt = (age.toIntOrNull() ?: initialAge).coerceIn(1, 120)
                        val birth = if (initial != null && ageInt == initialAge) initial.birthDateEpochMs
                        else com.example.dianzicheng.domain.BodyAlgorithm.birthDateFromAge(ageInt)
                        onConfirm(
                            finalName,
                            sex,
                            (height.toDoubleOrNull() ?: 170.0).coerceIn(50.0, 250.0),
                            birth,
                            initial?.referenceWeightKg ?: 0.0
                        )
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) {
                    Text("确定", fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun SexChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val accent = if (text == "男生") hyperPalette.accentBlue else hyperPalette.accentPurple
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.14f) else hyperPalette.trackBackground)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else MiuixTheme.colorScheme.onSurfaceContainerVariant
        )
    }
}

/** WebDAV 配置。 */
@Composable
fun WebDavConfigDialog(
    initialUrl: String,
    initialUsername: String,
    initialPassword: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onTest: (String, String, String) -> Unit,
    isOperating: Boolean
) {
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember(initialPassword) { mutableStateOf(initialPassword) }

    OverlayDialog(
        show = true,
        title = "配置 WebDAV 云同步",
        summary = "支持坚果云、Nextcloud、OwnCloud、NAS 等标准 WebDAV 服务。",
        onDismissRequest = onDismiss,
        surface = {
            Modifier
                .squircleSurface(color = MiuixTheme.colorScheme.background, cornerRadius = cornerRadius)
                .squircleBorder(width = 1.dp, color = MiuixTheme.colorScheme.outline, cornerRadius = cornerRadius)
        }
    ) {
        Column {
            TextField(
                value = url,
                onValueChange = { url = it },
                label = "服务器 URL",
                singleLine = true,
                modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                value = username,
                onValueChange = { username = it },
                label = "账号 / 用户名",
                singleLine = true,
                modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                value = password,
                onValueChange = { password = it },
                label = "密码 / 应用授权码",
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                Button(
                    onClick = { onTest(url, username, password) },
                    modifier = Modifier.weight(1f),
                    enabled = !isOperating,
                    colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
                ) {
                    if (isOperating) LoadingRing(color = MiuixTheme.colorScheme.primary, size = 16.dp)
                    else Text("测试连接", fontSize = 15.sp)
                }
                Button(
                    onClick = { onSave(url, username, password) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) {
                    Text("保存", fontSize = 16.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
            ) {
                Text("取消", fontSize = 15.sp)
            }
        }
    }
}

/** Health Connect 同步弹窗。 */
@Composable
fun HealthConnectSyncDialog(
    enabled: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onRequestPermissions: () -> Unit,
    onBatchSync: () -> Unit,
    syncProgress: String?,
    onDismiss: () -> Unit
) {
    val palette = hyperPalette
    OverlayDialog(
        show = true,
        title = "系统健康 (Health Connect)",
        summary = "开启并授权后，可将体重、体脂率、去脂体重、骨量、身体水分写入 Android 系统健康中心。",
        onDismissRequest = onDismiss,
        surface = {
            Modifier
                .squircleSurface(color = MiuixTheme.colorScheme.background, cornerRadius = cornerRadius)
                .squircleBorder(width = 1.dp, color = MiuixTheme.colorScheme.outline, cornerRadius = cornerRadius)
        }
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.trackBackground)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "自动同步至系统健康",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                    Text(
                        text = "称重保存后自动写入",
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggleEnabled)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onRequestPermissions,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    color = palette.trackBackground,
                    contentColor = MiuixTheme.colorScheme.onSurfaceContainer
                )
            ) {
                Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("申请健康中心读写权限", fontSize = 14.sp)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onBatchSync,
                modifier = Modifier.fillMaxWidth(),
                enabled = syncProgress == null,
                colors = ButtonDefaults.buttonColorsPrimary()
            ) {
                if (syncProgress != null) {
                    LoadingRing(color = Color.White, size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(syncProgress, fontSize = 14.sp)
                } else {
                    Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("批量同步全部历史记录", fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
            ) {
                Text("完成", fontSize = 16.sp)
            }
        }
    }
}

/** Zepp Life 配置。 */
@Composable
fun ZeppLifeConfigDialog(
    syncEnabled: Boolean = false,
    onToggleSync: (Boolean) -> Unit = {},
    onSyncLatest: () -> Unit = {},
    initialAccount: String,
    initialPassword: String,
    initialToken: String,
    initialUserId: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit,
    onTest: (String, String, String, String, (Boolean, String) -> Unit) -> Unit,
    isOperating: Boolean
) {
    var account by remember(initialAccount) { mutableStateOf(initialAccount) }
    var password by remember(initialPassword) { mutableStateOf(initialPassword) }
    var token by remember(initialToken) { mutableStateOf(initialToken) }
    var userId by remember(initialUserId) { mutableStateOf(initialUserId) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val palette = hyperPalette

    OverlayDialog(
        show = true,
        title = "Zepp Life 云端同步",
        summary = "支持华米账号密码登录提取 Token，或直接填入免密 AppToken 直连。",
        onDismissRequest = onDismiss,
        surface = {
            Modifier
                .squircleSurface(color = MiuixTheme.colorScheme.background, cornerRadius = cornerRadius)
                .squircleBorder(width = 1.dp, color = MiuixTheme.colorScheme.outline, cornerRadius = cornerRadius)
        }
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.trackBackground)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "自动上传到 Zepp 云端",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                    Text(
                        text = "称重保存后自动推送",
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                    )
                }
                Switch(checked = syncEnabled, onCheckedChange = onToggleSync)
            }
            if (syncEnabled) {
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onSyncLatest,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isOperating,
                    colors = ButtonDefaults.buttonColors(
                        color = palette.trackBackground,
                        contentColor = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                ) {
                    Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("立即上传最新测量数据", fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            TextField(
                value = account,
                onValueChange = { account = it },
                label = "Zepp/华米 手机号或邮箱",
                singleLine = true,
                modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                value = password,
                onValueChange = { password = it },
                label = "登录密码",
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                value = token,
                onValueChange = { token = it },
                label = "AppToken（可选）",
                singleLine = true,
                modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                value = userId,
                onValueChange = { userId = it },
                label = "User ID（可选）",
                singleLine = true,
                modifier = Modifier.border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).fillMaxWidth()
            )
            testResult?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = it,
                    fontSize = 12.sp,
                    color = if (it.startsWith("❌")) palette.accentRed else MiuixTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                Button(
                    onClick = {
                        testResult = "正在测试连接并获取 Token…"
                        onTest(account, password, token, userId) { success, msg ->
                            testResult = if (success) "✅ $msg" else "❌ $msg"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !isOperating,
                    colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
                ) {
                    if (isOperating) LoadingRing(color = MiuixTheme.colorScheme.primary, size = 16.dp)
                    else Text("测试 / 提取", fontSize = 15.sp)
                }
                Button(
                    onClick = { onSave(account, password, token, userId) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) {
                    Text("保存", fontSize = 16.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
            ) {
                Text("取消", fontSize = 15.sp)
            }
        }
    }
}

/** 小米健康配置：扫码登录、自动同步开关、连接测试与手动同步。 */
@Composable
fun MiHealthConfigDialog(
    syncEnabled: Boolean = false,
    onToggleSync: (Boolean) -> Unit = {},
    loggedIn: Boolean = false,
    userId: String = "",
    qrImage: ByteArray? = null,
    qrBusy: Boolean = false,
    qrStatus: String? = null,
    onStartQrLogin: () -> Unit = {},
    onCancelQrLogin: () -> Unit = {},
    onLogout: () -> Unit = {},
    onTest: ((Boolean, String) -> Unit) -> Unit = {},
    onSyncLatest: () -> Unit = {},
    onBatchSync: () -> Unit = {},
    syncProgress: String? = null,
    isOperating: Boolean = false,
    onDismiss: () -> Unit = {}
) {
    var testResult by remember { mutableStateOf<String?>(null) }
    val palette = hyperPalette
    val qrBitmap = remember(qrImage) {
        qrImage?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }

    OverlayDialog(
        show = true,
        title = "小米健康云同步",
        summary = "使用小米健康 App 扫码登录后，称重数据会通过小米健康私有云接口同步过去，包含体重与体成分。",
        onDismissRequest = onDismiss,
        surface = {
            Modifier
                .squircleSurface(color = MiuixTheme.colorScheme.background, cornerRadius = cornerRadius)
                .squircleBorder(width = 1.dp, color = MiuixTheme.colorScheme.outline, cornerRadius = cornerRadius)
        }
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.trackBackground)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "自动同步至小米健康",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                    Text(
                        text = if (loggedIn) "已登录${userId.ifBlank { "" }}" else "请先扫码登录",
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                    )
                }
                Switch(checked = syncEnabled, onCheckedChange = onToggleSync)
            }

            Spacer(Modifier.height(12.dp))
            if (qrBitmap != null) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "小米健康登录二维码",
                        modifier = Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = qrStatus ?: "请使用小米健康 App 扫描二维码登录",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onCancelQrLogin,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
                ) {
                    Text("取消扫码登录", fontSize = 14.sp)
                }
            } else {
                Button(
                    onClick = onStartQrLogin,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !qrBusy,
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) {
                    if (qrBusy) {
                        LoadingRing(color = Color.White, size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("正在获取二维码…", fontSize = 14.sp)
                    } else {
                        Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (loggedIn) "重新扫码登录" else "扫码登录小米健康", fontSize = 14.sp)
                    }
                }
                qrStatus?.let { status ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = status,
                        fontSize = 12.sp,
                        color = if (status.contains("失败")) palette.accentRed else MiuixTheme.colorScheme.onSurfaceContainerVariant
                    )
                }
            }

            if (loggedIn) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onLogout,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
                ) {
                    Text("退出登录并清除凭证", fontSize = 14.sp)
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSyncLatest,
                    modifier = Modifier.weight(1f),
                    enabled = !isOperating,
                    colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
                ) {
                    Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("同步最新记录", fontSize = 14.sp)
                }
                Button(
                    onClick = {
                        testResult = "正在测试小米健康连接…"
                        onTest { success, msg ->
                            testResult = if (success) "✅ $msg" else "❌ $msg"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !isOperating,
                    colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
                ) {
                    if (isOperating) LoadingRing(color = MiuixTheme.colorScheme.primary, size = 16.dp)
                    else Text("测试连接", fontSize = 14.sp)
                }
            }
            testResult?.let { result ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = result,
                    fontSize = 12.sp,
                    color = if (result.startsWith("❌")) palette.accentRed else MiuixTheme.colorScheme.primary
                )
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onBatchSync,
                modifier = Modifier.fillMaxWidth(),
                enabled = syncProgress == null && !isOperating,
                colors = ButtonDefaults.buttonColorsPrimary()
            ) {
                if (syncProgress != null) {
                    LoadingRing(color = Color.White, size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(syncProgress, fontSize = 14.sp)
                } else {
                    Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("批量同步全部历史记录", fontSize = 14.sp)
                }
            }

            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
            ) {
                Text("完成", fontSize = 16.sp)
            }
        }
    }
}

/** 运行日志查看器。 */
@Composable
fun LogViewerDialog(
    entries: List<AppLogger.LogEntry>,
    onDismiss: () -> Unit,
    onClear: () -> Unit,
    onShare: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()) }
    val palette = hyperPalette

    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) {
            try {
                listState.scrollToItem(entries.size - 1)
            } catch (_: Exception) {
            }
        }
    }

    OverlayDialog(
        show = true,
        title = "运行日志",
        summary = "${entries.size} 条记录 · 用于排查蓝牙连接问题",
        onDismissRequest = onDismiss,
        surface = {
            Modifier
                .squircleSurface(color = MiuixTheme.colorScheme.background, cornerRadius = cornerRadius)
                .squircleBorder(width = 1.dp, color = MiuixTheme.colorScheme.outline, cornerRadius = cornerRadius)
        }
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("AppLog", AppLogger.exportText())
                        )
                        Toast.makeText(context, "已复制全部日志", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        color = palette.trackBackground,
                        contentColor = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                ) {
                    Text("复制", fontSize = 14.sp)
                }
                Button(
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        color = palette.trackBackground,
                        contentColor = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                ) {
                    Text("分享", fontSize = 14.sp)
                }
                Button(
                    onClick = onClear,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        color = palette.accentRed.copy(alpha = 0.12f),
                        contentColor = palette.accentRed
                    )
                ) {
                    Text("清空", fontSize = 14.sp)
                }
            }

            Spacer(Modifier.height(10.dp))

            if (entries.isEmpty()) {
                Text(
                    text = "暂无日志",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                    modifier = Modifier.padding(vertical = 30.dp)
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.trackBackground)
                        .padding(8.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        LogRow(entry, timeFmt)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(color = MiuixTheme.colorScheme.surfaceContainerHighest, contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest)
            ) {
                Text("关闭", fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun LogRow(entry: AppLogger.LogEntry, timeFmt: SimpleDateFormat) {
    val palette = hyperPalette
    val levelColor = when (entry.level) {
        AppLogger.Level.DEBUG -> MiuixTheme.colorScheme.onSurfaceContainerVariant
        AppLogger.Level.INFO -> palette.accentBlue
        AppLogger.Level.WARN -> palette.accentOrange
        AppLogger.Level.ERROR -> palette.accentRed
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = timeFmt.format(Date(entry.timestamp)),
            fontSize = 9.5.sp,
            fontFamily = FontFamily.Monospace,
            color = MiuixTheme.colorScheme.onSurfaceContainerVariant
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = entry.level.name.take(1),
            fontSize = 9.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = levelColor
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "[${entry.tag}] ${entry.message}",
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            color = MiuixTheme.colorScheme.onSurfaceContainer,
            modifier = Modifier.weight(1f)
        )
    }
}
