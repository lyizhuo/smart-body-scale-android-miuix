package com.example.dianzicheng.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.dianzicheng.data.ble.BleScaleClient
import com.example.dianzicheng.data.local.AppLogger
import com.example.dianzicheng.data.repository.ScaleRepository
import com.example.dianzicheng.domain.BodyAlgorithm
import com.example.dianzicheng.domain.BodyMeasurement
import com.example.dianzicheng.domain.Sex
import com.example.dianzicheng.domain.FamilyMember
import com.example.dianzicheng.domain.ScaleModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

import com.example.dianzicheng.data.health.HealthConnectManager
import com.example.dianzicheng.data.local.PreferenceManager
import com.example.dianzicheng.data.sync.MiHealthSyncManager
import com.example.dianzicheng.data.sync.ZeppLifeSyncManager
import com.example.dianzicheng.data.phicomm.PhicommS7Manager
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** 日志标签，用于在 AppLogger 和 Logcat 中标识来源 */
private const val TAG = "ScaleVM"

/**
 * 称重主界面的 ViewModel，负责：
 * 1. 订阅 BleScaleClient 的体重、稳定状态、阻抗三路 Flow
 * 2. 订阅 PhicommS7Manager 的局域网 Wi-Fi UDP 称重数据流
 * 3. 在合适时机（稳定锁定 / 阻抗到达）触发测量数据保存
 * 4. 维护当前称量的会话状态，防止同一次称量生成重复记录
 * 5. 支持手动选择/绑定家庭成员，重新计算体脂率并更新数据库
 */
class ScaleViewModel(
    private val bleClient: BleScaleClient,
    private val repository: ScaleRepository,
    private val preferenceManager: PreferenceManager? = null,
    private val healthConnectManager: HealthConnectManager? = null,
    private val phicommS7Manager: PhicommS7Manager? = null,
    private val zeppLifeSyncManager: ZeppLifeSyncManager? = null,
    private val miHealthSyncManager: MiHealthSyncManager? = null
) : ViewModel() {

    /** 对外暴露的 UI 状态，使用 StateFlow 保证只读性 */
    private val _uiState = MutableStateFlow(ScaleUiState())
    val uiState: StateFlow<ScaleUiState> = _uiState.asStateFlow()

    /**
     * 当前称量会话 ID（UUID 字符串）。
     * 在 isStable=true 时生成，在下秤（weight=0 或 isStable=false 后延迟300ms）后清空。
     * 同一会话 ID 用于对数据库进行幂等写入（REPLACE），避免重复记录。
     */
    private var activeSessionId: String? = null

    /**
     * 当前称量会话开始的时间戳（毫秒）。
     * 在 isStable=true 时固定记录，供整个会话期间复用，
     * 确保阻抗补充写入时不会改变测量时间。
     */
    private var activeSessionTimestamp: Long = 0L

    /** 获取有效的会话时间戳，若为 0L 则兜底初始化为当前系统时间 */
    private fun getSessionTimestamp(): Long {
        if (activeSessionTimestamp <= 0L) {
            activeSessionTimestamp = System.currentTimeMillis()
        }
        return activeSessionTimestamp
    }

    /** 当前会话内是否已弹出过"发现新成员"提示，防止重复弹窗打扰用户 */
    private var hasAlertedForCurrentSession = false

    /** 差值确认：待用户确认保存的测量结果与匹配成员（null 表示无待确认项） */
    private var pendingSaveMeasurement: BodyMeasurement? = null
    private var pendingSaveMember: FamilyMember? = null

    /**
     * 上一次完成锁定的会话 ID。
     * 当用户离秤（activeSessionId 被清空）后，阻抗数据仍可能延迟到达，
     * 此时通过 lastLockedSessionId 找到对应记录进行补充更新。
     */
    private var lastLockedSessionId: String? = null

    /**
     * 当前锁定的体重值（公斤）。
     * 在 isStable=true 时写入，在 weight=0 时不重置（保留至下一次会话开始），
     * 供阻抗延迟到达时使用正确的体重参与计算。
     */
    private var currentLockedWeightKg = 0.0

    /**
     * 当前会话是否曾被中途打断（如踩空、跳下又立刻站回）。
     * 中断后再次稳定一般是全新一次称重；仅在归零后极短时间内重新锁定才允许续接。
     */
    private var sessionInterrupted = false

    /**
     * 当前会话是否已写入数据库。
     * 阻抗到达（真人赤脚测量的确定信号）或下秤时校验通过才会写库；
     * 短暂踩秤/放物品等无效会话不写库，避免历史被无关数据污染。
     */
    private var sessionCommitted = false

    /** 本次上秤时刻（体重首次 ≥3.0kg），用于下秤时计算在秤时长 */
    private var stepOnTimeMs = 0L

    /** 最近一次体重归零的时刻，用于判断再次锁定是否为短时续接 */
    private var lastWeightZeroMs = 0L

    /**
     * 最后一次「锁定体重值发生变化」的时刻（毫秒）。
     * 用于下秤时判断本次称重是否真正完成：只有当锁定值已稳定保持一段时间
     * （≥ STABLE_HOLD_REQUIRED_MS）才提交，否则视为「轻踩/物品划过」等无效称重丢弃。
     */
    private var lastLockedChangeMs = 0L

    /**
     * 「锁定值稳定保持后自动提交」的延迟任务。
     * 锁定体重值每变化一次即重置，稳定保持达到 STABLE_HOLD_REQUIRED_MS 后触发提交，
     * 不必等用户下秤，从而避免阿福秤「保持最终体重显示」阶段拖延记录。
     */
    private var stableCommitJob: Job? = null

    /** 体重稳定后「等待阻抗到达」的超时降级任务（穿袜/未踩电极时，超时后仅保存体重）。 */
    private var waitImpedanceJob: Job? = null

    /** 体重不稳定时的延迟清空会话 Job，重新稳定时取消该任务以防误清空 */
    private var clearSessionJob: Job? = null

    /** 斐讯 S7 Wi-Fi 称重上一次接收的时间戳、体重和系统接收时刻，用于 UDP 广播去重 */
    private var lastPhicommTimestampEpochMs = 0L
    private var lastPhicommWeightKg = 0.0
    private var lastPhicommReceiptTimeMs = 0L

    companion object {
        /** 归零后该时间窗口内重新锁定且体重接近，仍视为同一次称重（覆盖瞬时抖动） */
        private const val CONTINUATION_AFTER_ZERO_GRACE_MS = 2500L

        /** 同一会话内再次锁定的体重允许波动范围（公斤） */
        private const val WEIGHT_CONTINUATION_TOLERANCE_KG = 2.0

        /** 实时体重超出锁定值超过该幅度时，判定该锁定为爬升过程中的过早误报，作废会话 */
        private const val SUPERSEDE_THRESHOLD_KG = 3.0

        /**
         * 锁定体重值需保持稳定的最短时长（毫秒）。
         * 锁定值稳定保持达到该时长后，进入「体脂测量」阶段（等待真实阻抗），
         * 避免阿福秤「保持最终体重显示」阶段（约 5~7 秒）拖延记录时间。
         */
        private const val STABLE_HOLD_REQUIRED_MS = 1500L

        /**
         * 体重稳定后等待真实阻抗（D6 帧）的最长时长（毫秒）。
         * 超过该时长仍未收到阻抗（穿袜、未踩电极片等），降级为「仅体重」保存。
         * 实测阿福秤阻抗约在体重稳定后 6~7 秒才到达（官方三段式「体脂测量」阶段），
         * 故设为 10 秒留足余量，避免「先降级保存、阻抗又到达再覆盖」的闪烁。
         */
        private const val WAIT_IMPEDANCE_TIMEOUT_MS = 10000L
    }

    init {
        checkBluetoothAndLocationState()
        observeBle()        // 开始监听 BLE 数据流
        observePhicommS7()  // 开始监听斐讯 S7 Wi-Fi 局域网广播
        observeMembers()    // 开始监听家庭成员列表
        observePreferences()// 开始监听已配对设备偏好
    }

    /**
     * 监听家庭成员列表变化。
     *
     * 注意：只在用户已明确选择成员时，才同步更新该成员的最新信息（如修改了身高）；
     * 若未选择任何成员（selectedMember == null），保持 null 不自动绑定，
     * 以免干扰后续的智能自动匹配逻辑。
     *
     * 首次加载时，会尝试恢复上次会话中用户选择的成员（通过 PreferenceManager 持久化），
     * 从而让「顶部绑定成员下拉」默认停留在上一次的选项，而非每次重开都回到「全员智能自动匹配」。
     */
    private fun observeMembers() {
        viewModelScope.launch {
            combine(repository.getMembers(), preferenceManager?.selectedMemberId ?: kotlinx.coroutines.flow.flowOf(null)) { members, savedMemberId ->
                members to savedMemberId
            }.collect { (members, savedMemberId) ->
                _uiState.update { state ->
                    val currentSelected = state.selectedMember
                    val updatedSelected = if (currentSelected != null) {
                        // 同步已选成员的最新信息（如身高、出生日期变更）
                        members.firstOrNull { it.id == currentSelected.id } ?: currentSelected
                    } else if (savedMemberId != null) {
                        // 有历史选择时以它为准。
                        // 空串是「用户主动选了全员智能自动匹配」的标记，必须尊重，
                        // 否则只有一位成员时会被下面的自动选中规则覆盖回该成员——
                        // 表现就是「明明点了全员，过一会儿又变回自己」。
                        if (savedMemberId.isEmpty()) null
                        else members.firstOrNull { it.id == savedMemberId }
                    } else if (members.size == 1) {
                        // 首次使用且仅有唯一成员（如默认「自己」）时自动选中，无歧义
                        members.first()
                    } else {
                        null // 多成员且无历史选择时保持智能自动匹配模式
                    }
                    state.copy(
                        availableMembers = members,
                        selectedMember = updatedSelected
                    )
                }

                // 【关键修复】成员确定后，把其性别/年龄/身高同步给 BLE 客户端，
                // 供 AFU 体脂秤在握手后发送「用户参数指令」触发真实阻抗测量。
                // 仅当有明确选中成员时才更新；智能匹配模式（selectedMember == null）下
                // 若仅有一位成员也用它兜底，避免用默认参数导致阻抗测量失效。
                val memberForProfile = _uiState.value.selectedMember
                    ?: members.takeIf { it.size == 1 }?.first()
                if (memberForProfile != null) {
                    val age = BodyAlgorithm.ageAt(memberForProfile.birthDateEpochMs)
                    bleClient.updateUserProfile(
                        isMale = memberForProfile.sex == Sex.MALE,
                        age = age,
                        heightCm = memberForProfile.heightCm.toInt()
                    )
                }
            }
        }
    }

    /**
     * 用户手动选择成员（或切换为智能匹配模式）。
     *
     * 仅更新「当前选中的成员」，供下一次称重时决定数据归属；
     * 同时重置上一次的测量会话状态，确保下一个人称重时能生成全新的 session，
     * 避免把第二个人的数据误记为第一个人的 session（导致数据消失）。
     *
     * @param member 选择的成员；传 null 表示切换为智能自动匹配
     */
    fun selectMember(member: FamilyMember?) {
        _uiState.update { it.copy(selectedMember = member) }
        // 持久化本次选择，下次打开应用时恢复（null 表示「全员智能自动匹配」）
        viewModelScope.launch {
            // null 存空串而不是 null：区分「用户主动选了全员」与「从未选过」
            preferenceManager?.saveSelectedMemberId(member?.id ?: "")
        }
        // 重置上一次测量会话：清空锁定会话与已提交标记，让下一个人称重生成全新记录
        lastLockedSessionId = null
        activeSessionId = null
        currentLockedWeightKg = 0.0
        lastLockedChangeMs = 0L
        sessionCommitted = false
        sessionInterrupted = true
        stableCommitJob?.cancel()
        // 清空可能残留的差值确认挂起状态
        pendingSaveMeasurement = null
        pendingSaveMember = null
        _uiState.update { it.copy(showSaveConfirmAlert = false, saveConfirmDiffKg = 0.0) }
    }

    /**
     * 启动所有 BLE 数据 Flow 的监听。
     *
     * 四路 Flow 各自在独立协程中运行：
     * - connectionState：连接状态变更
     * - weight：实时体重数值
     * - isStable：体重是否稳定锁定
     * - impedance：体内阻抗（BIA 测量值）
     * - discoveredDevice：扫描发现的设备名称和 MAC
     */
    private fun observeBle() {
        // ── 连接状态 ──────────────────────────────────────────────────────────
        viewModelScope.launch {
            bleClient.connectionState.collect { state ->
                AppLogger.i(TAG, "BLE 连接状态变更: $state")
                _uiState.update { it.copy(connection = state) }
            }
        }

        // ── 实时体重 ──────────────────────────────────────────────────────────
        viewModelScope.launch {
            bleClient.weight.collect { weight ->
                val shouldClearImpedance = weight < 3.0 || !_uiState.value.isStable
                _uiState.update {
                    if (shouldClearImpedance) {
                        it.copy(liveWeightKg = weight, impedanceOhm = 0.0)
                    } else {
                        it.copy(liveWeightKg = weight)
                    }
                }
                if (weight >= 3.0) {
                    // 记录上秤时刻（仅在未记录时），供下秤时计算在秤时长
                    if (stepOnTimeMs == 0L) stepOnTimeMs = System.currentTimeMillis()

                    // 【核心修复】：若秤正处于稳定锁定状态，且示数发生更新（如秤端微调校准 5.50 -> 5.10）
                    // 因 StateFlow(isStable=true) 在值未变化时不会重复触发 isStable.collect，
                    // 必须在此处响应体重变动，同步更新 currentLockedWeightKg 并更新数据库，防止历史记录残留前置瞬态值！
                    if (bleClient.isStable.value && lastLockedSessionId != null && abs(weight - currentLockedWeightKg) >= 0.005) {
                        AppLogger.i(TAG, "锁定状态下示数校准更新: ${String.format("%.2f", currentLockedWeightKg)}kg -> ${String.format("%.2f", weight)}kg, sessionId=${lastLockedSessionId?.take(8)}")
                        currentLockedWeightKg = weight
                        lastLockedChangeMs = System.currentTimeMillis()
                        // 体重仍在变化：退回「体重测量」阶段
                        _uiState.update { it.copy(weightStable = false) }
                        val sessionId = lastLockedSessionId!!
                        activeSessionId = sessionId
                        // 【修复】锁定期校准仅更新内存/展示，不立即写库，待下秤时统一提交最终值
                        processMeasurement(
                            sessionId = sessionId,
                            timestamp = getSessionTimestamp(),
                            commitToDb = false,
                            explicitWeight = weight
                        )
                        // 锁定值已变化，重置「稳定后自动提交」定时器
                        scheduleStableCommit(sessionId)
                    }

                    // 过早锁定作废：秤可能在体重爬升过程中误报"稳定"（如爬到 18kg 时），
                    // 若实际体重随后显著超出锁定值，说明那次锁定是中间值，作废对应会话，
                    // 避免产生一条远低于真实体重的垃圾记录
                    val supersededId = lastLockedSessionId
                    if (supersededId != null && weight > currentLockedWeightKg + SUPERSEDE_THRESHOLD_KG) {
                        AppLogger.i(TAG, "检测到过早锁定 (锁定 ${String.format("%.2f", currentLockedWeightKg)}kg < 实际 ${String.format("%.2f", weight)}kg)，作废会话 ${supersededId.take(8)}")
                        if (sessionCommitted) {
                            // 垃圾记录可能已被阻抗抢先写入数据库：撤销它
                            viewModelScope.launch {
                                try {
                                    repository.deleteMeasurementById(supersededId)
                                } catch (e: Exception) {
                                    AppLogger.e(TAG, "撤销过早锁定记录失败: ${e.message}")
                                }
                            }
                        }
                        healthSyncJob?.cancel()
                        activeSessionId = null
                        lastLockedSessionId = null
                        sessionCommitted = false
                        _uiState.update { it.copy(currentMeasurement = null) }
                    }
                } else if (weight <= 0.0) {
                    val sessionId = activeSessionId ?: lastLockedSessionId
                    // 只有确实存在本次测量会话时，0.0 才代表「用户离秤」。
                    // 应用刚启动 / 未上秤时 BLE 也会推 0.0，此时不能把阶段误设成「测量完成」。
                    if (sessionId != null) {
                        _uiState.update { it.copy(measurementStage = 2) }
                    }
                    // 用户已离秤：测量流程结束，进度条进入「测量完成」阶段。
                    // 体重稳定时已先保存体重，此处仅在尚未保存时兜底提交。
                    val heldStableLongEnough = lastLockedChangeMs > 0L &&
                        System.currentTimeMillis() - lastLockedChangeMs >= STABLE_HOLD_REQUIRED_MS
                    if (sessionId != null && !sessionCommitted && pendingSaveMeasurement == null && currentLockedWeightKg >= 3.0 && heldStableLongEnough) {
                        AppLogger.i(TAG, "下秤，兜底提交本次测量: sessionId=${sessionId.take(8)}")
                        // 下秤立即保存（只想量体重时无需继续等阻抗超时），取消等阻抗任务
                        waitImpedanceJob?.cancel()
                        waitImpedanceJob = null
                        // 提交决策交由 processMeasurement 内部完成（差值 ≥5kg 会挂起等待确认）
                        processMeasurement(sessionId, getSessionTimestamp(), commitToDb = true)
                    } else if (sessionId != null && !sessionCommitted && currentLockedWeightKg >= 3.0 && !heldStableLongEnough) {
                        // 体重未稳定保持足够时长就下秤：判定为轻踩/无效称重，丢弃本次会话
                        AppLogger.i(TAG, "下秤时体重未稳定保持足够时长，判定为无效称重，丢弃会话: sessionId=${sessionId.take(8)}")
                        activeSessionId = null
                        lastLockedSessionId = null
                        sessionCommitted = false
                        currentLockedWeightKg = 0.0
                        _uiState.update { it.copy(currentMeasurement = null) }
                    }
                    activeSessionId = null
                    hasAlertedForCurrentSession = false
                    sessionInterrupted = true
                    stepOnTimeMs = 0L
                    lastWeightZeroMs = System.currentTimeMillis()
                    // 阻抗可能延迟到达：保留 lastLockedSessionId 3 秒补写窗口，
                    // 之后清除，防止上一人的阻抗被误写入下一人的会话
                    val sessionIdToClear = lastLockedSessionId
                    if (sessionIdToClear != null) {
                        viewModelScope.launch {
                            delay(3000)
                            if (lastLockedSessionId == sessionIdToClear) {
                                lastLockedSessionId = null
                            }
                        }
                    }
                }
            }
        }

        // ── 稳定状态 ──────────────────────────────────────────────────────────
        viewModelScope.launch {
            bleClient.isStable.collect { stable ->
                if (stable) {
                    _uiState.update { it.copy(isStable = true) }
                    clearSessionJob?.cancel()
                    val w = bleClient.weight.value
                    if (w >= 3.0) {
                        // 归零后极短时间内重新锁定且体重接近：仍属同一次称重
                        // （覆盖秤的瞬时抖动、重心移动导致的短暂归零）
                        val interruptionWithinGrace = sessionInterrupted
                            && lastWeightZeroMs > 0
                            && System.currentTimeMillis() - lastWeightZeroMs <= CONTINUATION_AFTER_ZERO_GRACE_MS
                        val isContinuation = lastLockedSessionId != null
                            && (!sessionInterrupted || (interruptionWithinGrace && abs(w - currentLockedWeightKg) <= WEIGHT_CONTINUATION_TOLERANCE_KG))
                        if (isContinuation) {
                            val sessionId = lastLockedSessionId!!
                            activeSessionId = sessionId
                            currentLockedWeightKg = w
                            if (interruptionWithinGrace) sessionInterrupted = false
                            AppLogger.i(TAG, "体重再次稳定(同一会话): ${String.format("%.2f", w)} kg, sessionId=${sessionId.take(8)}")
                            // 同一会话体重微调：仅更新内存/展示，不立即写库，待下秤时统一提交最终值
                            processMeasurement(
                                sessionId = sessionId,
                                timestamp = getSessionTimestamp(),
                                commitToDb = false,
                                explicitImpedance = bleClient.impedance.value,
                                explicitWeight = w
                            )
                        } else {
                            currentLockedWeightKg = w
                            lastLockedChangeMs = System.currentTimeMillis()
                            // 新会话锁定：体重测量阶段刚开始，体重尚未稳定保持；
                            // 同时清空上一次的测量结果，避免「一碰秤就显示测量完成」的残留
                            _uiState.update {
                                it.copy(weightStable = false, measurementStage = 0, currentMeasurement = null)
                            }
                            AppLogger.i(TAG, "体重锁定稳定: ${String.format("%.2f", w)} kg")
                            val newSessionId = java.util.UUID.randomUUID().toString()
                            activeSessionId = newSessionId
                            lastLockedSessionId = newSessionId
                            activeSessionTimestamp = System.currentTimeMillis()
                            sessionInterrupted = false
                            sessionCommitted = false
                            // 【修复】锁定时仅更新内存/展示，不立即写库；待稳定保持足够时长后自动提交
                            processMeasurement(
                                sessionId = newSessionId,
                                timestamp = activeSessionTimestamp,
                                commitToDb = false,
                                explicitImpedance = bleClient.impedance.value,
                                explicitWeight = w
                            )
                            // 锁定值稳定后自动提交定时器
                            scheduleStableCommit(newSessionId)
                        }
                    }
                } else {
                    // 体重不稳定：UI 上的阻抗立即归零，防止动态变动时残留上一轮阻抗
                    _uiState.update { it.copy(isStable = false, impedanceOhm = 0.0) }
                    // 延迟 2000ms 后清空 activeSessionId，
                    // 给秤端锁定后测算 BIA 阻抗留出充分的计算与通知写入窗口期。
                    // 使用受管协程句柄，避免新稳定事件被先前的延迟任务误销毁。
                    clearSessionJob?.cancel()
                    clearSessionJob = viewModelScope.launch {
                        delay(2000)
                        if (!_uiState.value.isStable) {
                            activeSessionId = null
                            hasAlertedForCurrentSession = false
                        }
                    }
                }
            }
        }

        // ── 阻抗（BIA） ──────────────────────────────────────────────────────
        viewModelScope.launch {
            bleClient.impedance.collect { imp ->
                _uiState.update { it.copy(impedanceOhm = imp) }
                // 阻抗到达说明是真人赤脚测量：复用已有 sessionId 和时间戳，
                // 确认会话有效并立即写库（阻抗可能晚于下秤到达，此处兜底提交）
                val sessionId = activeSessionId ?: lastLockedSessionId ?: _uiState.value.currentMeasurement?.id
                // 实时体重已远超锁定值时，该锁定是爬升中的过早误报，不可提交
                // （实时体重为 0 表示已下秤，属于延迟阻抗补写，放行）
                val liveWeight = bleClient.weight.value
                val lockStillValid = liveWeight <= 0.0 || liveWeight <= currentLockedWeightKg + SUPERSEDE_THRESHOLD_KG
                if (imp > 0.0 && sessionId != null && currentLockedWeightKg >= 3.0 && lockStillValid) {
                    AppLogger.i(TAG, "收到阻抗数据: ${imp.toInt()} Ω，更新记录 sessionId=${sessionId.take(8)}")
                    // 阻抗到达：真实体脂数据到齐，进入「测量完成」阶段，并用真实阻抗覆盖保存。
                    waitImpedanceJob?.cancel()
                    waitImpedanceJob = null
                    _uiState.update { it.copy(measurementStage = 2) }
                    processMeasurement(
                        sessionId = sessionId,
                        timestamp = getSessionTimestamp(),
                        commitToDb = true,
                        explicitImpedance = imp
                    )
                }
            }
        }

        // ── 已发现设备 ────────────────────────────────────────────────────────
        viewModelScope.launch {
            bleClient.discoveredDevice.collect { pair ->
                _uiState.update {
                    it.copy(
                        discoveredDeviceName = pair?.first,
                        discoveredDeviceMac = pair?.second
                    )
                }
            }
        }

        // ── 候选设备列表 ──────────────────────────────────────────────────────
        viewModelScope.launch {
            bleClient.discoveredScales.collect { list ->
                _uiState.update { state ->
                    val wifiScales = state.discoveredScales.filter { it.isWifiScale }
                    val merged = (list + wifiScales).distinctBy { it.address }
                    state.copy(discoveredScales = merged)
                }
            }
        }
    }

    /**
     * 监听已配对设备 MAC 与名称的变化，更新 UI 状态。
     */
    private fun observePreferences() {
        val pref = preferenceManager ?: return
        viewModelScope.launch {
            combine(pref.pairedMac, pref.pairedDeviceName) { mac, name ->
                Pair(mac, name)
            }.collect { (mac, name) ->
                bleClient.lastPairedMac = mac
                _uiState.update {
                    it.copy(
                        pairedDeviceMac = mac,
                        pairedDeviceName = name,
                        isDeviceRemembered = !mac.isNullOrEmpty()
                    )
                }
                if (mac.isNullOrEmpty()) {
                    // 若当前正处于手动配对扫描模式，绝不调用 disconnectAndReset() 中断配对扫描
                    if (!bleClient.isPairingMode) {
                        bleClient.disconnectAndReset()
                    }
                } else if (!bleClient.isPairingMode) {
                    if (bleClient.connectionState.value == BleScaleClient.ConnectionState.IDLE && bleClient.isBluetoothEnabled()) {
                        startScanning()
                    }
                }
            }
        }
        viewModelScope.launch {
            pref.selectedScaleModel.collect { modelId ->
                val model = ScaleModel.fromId(modelId)
                _uiState.update { it.copy(selectedScaleModel = model) }
                bleClient.preferredModel = model
            }
        }
    }

    /**
     * 用户切换体脂秤型号偏好。
     * 同步更新 UI 状态、BLE 客户端优先协议，并持久化到 DataStore。
     */
    fun selectScaleModel(model: ScaleModel) {
        _uiState.update { it.copy(selectedScaleModel = model) }
        bleClient.preferredModel = model
        preferenceManager?.let { pref ->
            viewModelScope.launch {
                pref.saveSelectedScaleModel(model.id)
            }
        }
    }

    /** 直接连接指定 MAC 地址的设备（跳过扫描步骤，用于已知设备快速重连） */
    fun connectToMac(mac: String) {
        bleClient.connectMac(mac)
    }

    /**
     * 计算当前称量的测量结果，并按需写入数据库。
     *
     * 调用时机：
     * 1. [bleClient.isStable] 锁定（commitToDb=false，仅计算与展示）
     * 2. [bleClient.impedance] 收到有效阻抗（commitToDb=true，确认有效立即写库）
     * 3. 下秤时在秤时长校验通过（commitToDb=true，会话结束提交）
     *
     * 写入策略：
     * - 同一 sessionId 使用 REPLACE 策略，确保同次称量只保留一条最新记录
     * - 未通过有效性校验的会话（短暂踩秤等）不会触发数据库写入
     * - 无匹配成员时只保存体重，体脂等全部为 0，不使用虚假参数
     *
     * @param sessionId  本次称量的唯一会话 ID（UUID 字符串）
     * @param timestamp  本次称量开始时的时间戳（毫秒，固定值，不随多次保存改变）
     * @param commitToDb 是否写入数据库（及触发参考体重更新与 Health Connect 同步）
     * @param allowConfirm 是否允许在此刻弹出「体重差异确认」。体重稳定保持后仅先保存体重，
     *                     此时不能弹；只有阻抗到达或下秤进入最终保存阶段才允许。
     * @param explicitImpedance 显式指定的阻抗值（Ω），null 表示默认从 BLE 读取
     */
    private fun processMeasurement(
        sessionId: String,
        timestamp: Long,
        commitToDb: Boolean,
        allowConfirm: Boolean = true,
        explicitImpedance: Double? = null,
        explicitWeight: Double? = null
    ) {
        val weight = explicitWeight ?: currentLockedWeightKg
        currentLockedWeightKg = weight
        if (weight < 3.0) return // 体重过低，不处理（防止误触、放物品等情况）
        val impedance = explicitImpedance ?: bleClient.impedance.value

        viewModelScope.launch {
            try {
                AppLogger.d(TAG, "处理测量: weight=${String.format("%.2f", weight)} kg, impedance=${impedance.toInt()} Ω, commit=$commitToDb, sessionId=${sessionId.take(8)}")

                // 严格使用用户手动选择的成员；若未选择则通过智能匹配查找
                val targetMember = _uiState.value.selectedMember
                    ?: repository.getBestMember(weight)

                val measurement = if (targetMember != null) {
                    // 有匹配成员：使用真实身体参数计算 BIA 指标
                    BodyAlgorithm.calculate(
                        weightKg = weight,
                        impedanceOhm = impedance,
                        sex = targetMember.sex,
                        heightCm = targetMember.heightCm,
                        birthDateEpochMs = targetMember.birthDateEpochMs,
                        measuredAtEpochMs = timestamp
                    )
                } else {
                    // 没有精确匹配到成员时（如首测新成员、体重差异悬殊、或未建成员）：
                    // 获取参考身高：已选成员 > 首个可用成员 > 默认 170.0cm，确保 BMI 始终有效计算呈现在卡片上
                    val fallbackMember = _uiState.value.selectedMember
                        ?: _uiState.value.availableMembers.firstOrNull()
                    val heightCm = fallbackMember?.heightCm ?: 170.0
                    val heightM = (heightCm.coerceIn(50.0, 250.0)) / 100.0
                    val calculatedBmi = if (weight > 0.0) {
                        (weight / (heightM * heightM)).coerceIn(1.0, 100.0)
                    } else 0.0

                    BodyMeasurement(
                        id = "",
                        measuredAtEpochMs = timestamp,
                        weightKg = weight,
                        impedanceOhm = impedance,
                        bmi = calculatedBmi,
                        bodyFatPct = 0.0,
                        muscleKg = 0.0,
                        waterPct = 0.0,
                        proteinPct = 0.0,
                        boneMassKg = 0.0,
                        memberId = fallbackMember?.id,
                        memberNameSnapshot = fallbackMember?.name
                    )
                }

                // 强制使用本次会话的固定时间戳，覆盖 BodyAlgorithm 内部的 System.currentTimeMillis()，
                // 确保多次写入的时间戳完全一致
                val finalMeasurement = measurement.copy(
                    id = sessionId,
                    measuredAtEpochMs = timestamp
                )

                var displayMeasurement = finalMeasurement
                var matchedMember: FamilyMember? = targetMember
                var savedNow = false

                if (commitToDb) {
                    AppLogger.d(TAG, "目标成员: ${targetMember?.name ?: "未匹配 (仅保存体重)"}")

                    // 差值确认：同一成员本次体重与「最近一次测量体重」相差 ≥ 5kg 时，
                    // 先弹确认框让用户决定是否保存，避免误记（如放物品、他人误用等）。
                    val lastWeight = targetMember?.let { m ->
                        repository.getLatestWeightForMember(m.id)
                    }
                    val needConfirm = lastWeight != null &&
                        kotlin.math.abs(lastWeight - weight) >= 5.0

                    if (needConfirm && allowConfirm) {
                        // 挂起保存，等待用户确认；暂不写库
                        pendingSaveMeasurement = finalMeasurement
                        pendingSaveMember = targetMember
                        _uiState.update {
                            it.copy(
                                showSaveConfirmAlert = true,
                                saveConfirmDiffKg = kotlin.math.abs(lastWeight - weight)
                            )
                        }
                        AppLogger.i(TAG, "体重差 ${String.format("%.2f", kotlin.math.abs(lastWeight - weight))}kg，等待用户确认是否保存")
                    } else if (needConfirm) {
                        // 体重稳定保持阶段：先保存体重，但不要提前弹确认框。
                        // 本次会话暂不写库；等阻抗到达或下秤最终保存时再走确认流程。
                        AppLogger.i(TAG, "体重差 ${String.format("%.2f", kotlin.math.abs(lastWeight - weight))}kg，推迟到最终保存阶段再确认")
                    } else {
                        // 差值正常（或该成员无历史记录），直接保存
                        doSave(finalMeasurement, targetMember, sessionId).let {
                            displayMeasurement = it.first
                            matchedMember = it.second
                        }
                        savedNow = true
                    }
                }

                // 判断是否需要弹出"发现新成员"提示（仅在没有差值确认弹窗时）：
                // 匹配成员的参考体重与本次体重差距超过 7 kg，且用户未手动选择成员
                val diff = matchedMember?.let {
                    kotlin.math.abs(it.referenceWeightKg - weight)
                } ?: 100.0
                val userManuallySelected = _uiState.value.selectedMember != null
                val isOffScale = !bleClient.isStable.value
                val shouldShowAlert = isOffScale
                    && !hasAlertedForCurrentSession
                    && diff > 7.0
                    && !userManuallySelected
                    && !_uiState.value.showSaveConfirmAlert
                if (shouldShowAlert) {
                    hasAlertedForCurrentSession = true // 本会话内只弹一次
                }

                // 仅已实际写库的记录才同步 Health Connect（防抖，同一次称重只写入一次）
                if (savedNow) {
                    scheduleHealthSync(displayMeasurement)
                }

                // 更新 UI 状态：仅在真正保存成功（savedNow）时才写入 currentMeasurement。
                // currentMeasurement 语义 = 「已保存的完整测量结果」，用于驱动「测量完成」阶段与结果卡片；
                // 若每次 processMeasurement（含体重测量中 commitToDb=false）都写入，会导致
                // 一碰秤 currentMeasurement 即非 null，进度条误判为「测量完成」。
                _uiState.update {
                    it.copy(
                        currentMeasurement = if (savedNow) displayMeasurement else it.currentMeasurement,
                        showNewMemberAlert = if (shouldShowAlert) true else it.showNewMemberAlert
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("ScaleViewModel", "Error in processMeasurement", e)
            }
        }
    }

    /** 关闭"发现新成员"提示弹窗 */
    fun dismissAlert() {
        _uiState.update { it.copy(showNewMemberAlert = false) }
    }

    /** 消费「测量完成」Toast 触发器，防止返回首页时重复弹出 */
    fun consumeMeasuredToast() {
        _uiState.update { it.copy(measuredToastTrigger = 0) }
    }

    /**
     * 真正执行测量数据写库（供差值正常时直接保存，以及差值确认后用户点「保存」时调用）。
     *
     * @param measurement 待保存的测量结果
     * @param targetMember 匹配的成员（可能为 null，仅保存体重）
     * @param sessionId 会话 ID（用于幂等 REPLACE）
     * @return 保存后的最终测量结果与成员（first=测量结果, second=匹配成员）
     */
    private suspend fun doSave(
        measurement: BodyMeasurement,
        targetMember: FamilyMember?,
        sessionId: String
    ): Pair<BodyMeasurement, FamilyMember?> {
        return try {
            val r = repository.saveMeasurement(
                measurement,
                targetMember = targetMember,
                existingId = sessionId
            )
            sessionCommitted = true
            AppLogger.i(TAG, "保存成功: id=${sessionId.take(8)}, weight=${String.format("%.2f", measurement.weightKg)} kg, member=${r.second?.name ?: "无"}")
            // 触发 UI 弹出「测量完成」Toast 提示
            _uiState.update {
                it.copy(measuredToastTrigger = it.measuredToastTrigger + 1)
            }
            r
        } catch (e: Exception) {
            AppLogger.e(TAG, "保存失败: ${e.message}")
            android.util.Log.e("ScaleViewModel", "Database save failed", e)
            measurement to targetMember
        }
    }

    /** 差值确认：用户点击「保存」，执行挂起的测量写库 */
    fun confirmPendingSave() {
        val measurement = pendingSaveMeasurement ?: run {
            _uiState.update { it.copy(showSaveConfirmAlert = false, saveConfirmDiffKg = 0.0) }
            return
        }
        val member = pendingSaveMember
        val sessionId = measurement.id
        pendingSaveMeasurement = null
        pendingSaveMember = null
        _uiState.update { it.copy(showSaveConfirmAlert = false, saveConfirmDiffKg = 0.0) }

        viewModelScope.launch {
            val (saved, matched) = doSave(measurement, member, sessionId)
            _uiState.update { it.copy(currentMeasurement = saved) }
            scheduleHealthSync(saved)
            AppLogger.i(TAG, "用户确认保存: weight=${String.format("%.2f", measurement.weightKg)} kg")
        }
    }

    /** 差值确认：用户点击「丢弃」，不保存本次测量 */
    fun discardPendingSave() {
        val measurement = pendingSaveMeasurement
        pendingSaveMeasurement = null
        pendingSaveMember = null
        _uiState.update { it.copy(showSaveConfirmAlert = false, saveConfirmDiffKg = 0.0) }
        // 作废已挂起的会话记录（若之前有 commitToDb=false 的展示，仅清空当前测量展示）
        measurement?.let { m ->
            viewModelScope.launch {
                try {
                    repository.deleteMeasurementById(m.id)
                } catch (e: Exception) {
                    AppLogger.w(TAG, "作废挂起记录失败: ${e.message}")
                }
            }
        }
        sessionCommitted = true // 标记本会话已处理，避免后续重复提交
        AppLogger.i(TAG, "用户丢弃本次测量: weight=${String.format("%.2f", measurement?.weightKg ?: 0.0)} kg")
    }

    /**
     * 启动/重置「锁定值稳定保持后进入体脂测量阶段」的延迟任务。
     *
     * 每次锁定体重值发生变化时调用本方法，会取消上一次的延迟任务并重新计时。
     * 当锁定值保持稳定达到 STABLE_HOLD_REQUIRED_MS 后，标记体重已稳定（进入「体脂测量」阶段），
     * 但【不立即保存】——等待真实阻抗（D6 帧）到达后再由阻抗 collect 触发保存，
     * 从而让「体脂测量 → 测量完成」的进度条正确跟随真实阻抗到达时机。
     *
     * 边界处理：若长时间（WAIT_IMPEDANCE_TIMEOUT_MS）仍未收到阻抗（如穿袜、未踩电极），
     * 则降级为「仅体重」保存，避免记录永久悬空。
     */
    private fun scheduleStableCommit(sessionId: String) {
        stableCommitJob?.cancel()
        stableCommitJob = viewModelScope.launch {
            delay(STABLE_HOLD_REQUIRED_MS)
            // 触发时校验：会话仍有效、未提交、无待确认的挂起保存、当前仍处于锁定状态、锁定值未再变化
            if (!sessionCommitted &&
                pendingSaveMeasurement == null &&
                activeSessionId == sessionId &&
                bleClient.isStable.value &&
                currentLockedWeightKg >= 3.0
            ) {
                // 体重已真正稳定保持（不再爬升），进入「体脂测量」阶段
                _uiState.update { it.copy(weightStable = true, measurementStage = 1) }
                AppLogger.i(TAG, "体重已稳定保持 ${STABLE_HOLD_REQUIRED_MS}ms，进入体脂测量阶段: sessionId=${sessionId.take(8)}")

                // 【关键】体重稳定即先保存体重记录，不再等阻抗：
                // 这样「只想量体重」的用户下秤时记录已存在，可立即结束测量；
                // 若之后收到阻抗帧，会由 impedance collect 以带体脂的完整结果覆盖。
                // 进度条阶段由 measurementStage 状态机控制，先保存体重不会误跳到「测量完成」。
                processMeasurement(
                    sessionId = sessionId,
                    timestamp = getSessionTimestamp(),
                    commitToDb = true,
                    allowConfirm = false
                )
            }
        }
    }

    /** 待执行的 Health Connect 防抖同步任务 */
    private var healthSyncJob: Job? = null

    /**
     * 防抖同步外部健康中心（Health Connect / 小米体脂秤 BLE 广播 / Zepp Life 云端）。
     * 同一次称重的"稳定保存"与"阻抗补写"会先后触发本方法，
     * 取消前一个延迟任务，确保每次称重阻抗补全后再执行同步。
     */
    private fun scheduleHealthSync(measurement: BodyMeasurement) {
        val prefs = preferenceManager ?: return
        healthSyncJob?.cancel()
        healthSyncJob = viewModelScope.launch {
            delay(2000)

            // 1. 系统 Health Connect 同步
            val hc = healthConnectManager
            if (hc != null) {
                try {
                    val enabled = prefs.healthConnectEnabled.first()
                    if (enabled) {
                        if (!hc.isAvailable()) {
                            AppLogger.w(TAG, "Health Connect 同步已开启但不可用: ${hc.unavailableReason()}")
                        } else if (!hc.hasWritePermissions()) {
                            AppLogger.w(TAG, "Health Connect 同步已开启但缺少写入权限，请到“我的”页重新授权")
                        } else {
                            hc.writeMeasurement(measurement)
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e(TAG, "Health Connect auto sync failed", e)
                }
            }

            // 2. Zepp Life (华米云) 云端接口同步
            val zepp = zeppLifeSyncManager
            if (zepp != null) {
                try {
                    val zeppEnabled = prefs.zeppLifeSyncEnabled.first()
                    if (zeppEnabled) {
                        AppLogger.i(TAG, "称重完成，触发 Zepp Life 云端同步...")
                        zepp.uploadMeasurement(
                            weightKg = measurement.weightKg,
                            impedance = measurement.impedanceOhm.toInt(),
                            timestampMillis = measurement.measuredAtEpochMs
                        )
                    }
                } catch (e: Exception) {
                    AppLogger.e(TAG, "Zepp Life 云端同步异常: ${e.message}")
                }
            }

            // 3. 小米健康 (Mi Fitness 中国区) 私有云接口同步
            val miHealth = miHealthSyncManager
            if (miHealth != null) {
                try {
                    val miHealthEnabled = prefs.miHealthSyncEnabled.first()
                    if (miHealthEnabled) {
                        AppLogger.i(TAG, "称重完成，触发小米健康云端同步...")
                        miHealth.uploadMeasurement(measurement, requireEnabled = true)
                    }
                } catch (e: Exception) {
                    AppLogger.e(TAG, "小米健康云端同步异常: ${e.message}")
                }
            }
        }
    }

    /** 斐讯 S7 局域网称重完成后的复位任务 */
    private var phicommInactivityJob: Job? = null

    /**
     * 监听斐讯 S7 / S7 PE Wi-Fi 局域网 UDP 广播称重数据。
     *
     * 当用户在局域网内的斐讯 S7 上完成称重并稳定后，设备会向全网广播 UDP 报文，
     * 本监听器自动捕获、更新 UI 状态并入库保存。
     */
    private fun observePhicommS7() {
        val s7 = phicommS7Manager ?: return

        // 监听斐讯 S7 局域网设备探测发现
        viewModelScope.launch {
            s7.discoveredDevice.collect { device ->
                if (device != null) {
                    val s7Item = BleScaleClient.DiscoveredScaleDevice(
                        name = device.first,
                        address = device.second,
                        rssi = 0,
                        isBroadcastScale = false,
                        isWifiScale = true
                    )
                    _uiState.update { state ->
                        val updatedList = (state.discoveredScales.filter { it.address != device.second } + s7Item)
                        state.copy(
                            discoveredScales = updatedList,
                            discoveredDeviceName = state.discoveredDeviceName ?: device.first,
                            discoveredDeviceMac = state.discoveredDeviceMac ?: device.second
                        )
                    }
                }
            }
        }

        // 监听斐讯 S7 称重数据广播
        viewModelScope.launch {
            s7.weightFlow.collect { meas ->
                AppLogger.i(TAG, "收到斐讯 S7 Wi-Fi 称重数据: ${meas.weightKg} kg, MAC: ${meas.mac}")
                val w = meas.weightKg
                if (w < 3.0) return@collect

                // 若处于配对扫描模式，不将称重数据入库
                if (bleClient.isPairingMode) return@collect

                // 若已记住设备，严格校验 MAC 地址匹配，防止局域网内其他斐讯 S7 串台或覆盖其他品牌秤
                val pairedMac = bleClient.lastPairedMac
                val normalizedMeasMac = meas.mac.replace("-", ":").trim()
                val normalizedPairedMac = pairedMac?.replace("-", ":")?.trim()
                if (normalizedPairedMac.isNullOrEmpty() || !normalizedMeasMac.equals(normalizedPairedMac, ignoreCase = true)) {
                    AppLogger.d(TAG, "收到非绑定设备或未绑定时的斐讯 S7 称重广播，忽略: ${meas.mac} (绑定: $pairedMac)")
                    return@collect
                }

                val now = System.currentTimeMillis()
                // 重复 UDP 广播报文过滤 (防抖：短时间内相同的体重与时间戳视为重传，避免重复存库)
                val isExactDuplicate = (now - lastPhicommReceiptTimeMs < 5000L && meas.timestampEpochMs == lastPhicommTimestampEpochMs && kotlin.math.abs(w - lastPhicommWeightKg) < 0.05)
                    || (now - lastPhicommReceiptTimeMs < 1500L && kotlin.math.abs(w - lastPhicommWeightKg) < 0.05)

                if (isExactDuplicate && lastLockedSessionId != null) {
                    AppLogger.d(TAG, "忽略斐讯 S7 重复 UDP 广播报文: ${w}kg")
                    return@collect
                }

                val isContinuation = lastLockedSessionId != null
                    && (now - lastPhicommReceiptTimeMs <= 5000L)
                    && kotlin.math.abs(w - currentLockedWeightKg) <= WEIGHT_CONTINUATION_TOLERANCE_KG

                val sessionId = if (isContinuation) {
                    lastLockedSessionId!!
                } else {
                    java.util.UUID.randomUUID().toString()
                }

                lastPhicommTimestampEpochMs = meas.timestampEpochMs
                lastPhicommWeightKg = w
                lastPhicommReceiptTimeMs = now

                activeSessionId = sessionId
                lastLockedSessionId = sessionId
                currentLockedWeightKg = w
                if (!isContinuation) {
                    activeSessionTimestamp = meas.timestampEpochMs
                }

                _uiState.update {
                    it.copy(
                        liveWeightKg = w,
                        isStable = true,
                        connection = BleScaleClient.ConnectionState.MEASURING,
                        discoveredDeviceName = "斐讯 S7 (Wi-Fi)",
                        discoveredDeviceMac = meas.mac
                    )
                }

                // Wi-Fi 秤直接上报稳定数据，立即持久化入库（显式传入阻抗 0.0，避免读取残留的 BLE 阻抗）
                processMeasurement(
                    sessionId = sessionId,
                    timestamp = activeSessionTimestamp,
                    commitToDb = true,
                    explicitImpedance = 0.0
                )

                // 2.5 秒后复位状态为 CONNECTED，等待下次称重
                phicommInactivityJob?.cancel()
                phicommInactivityJob = viewModelScope.launch {
                    delay(2500)
                    _uiState.update {
                        it.copy(
                            liveWeightKg = 0.0,
                            isStable = false,
                            impedanceOhm = 0.0,
                            connection = BleScaleClient.ConnectionState.CONNECTED
                        )
                    }
                }
            }
        }
    }

    /**
     * 重置测量相关的会话状态与实时 UI。
     */
    private fun resetMeasurementUi() {
        activeSessionId = null
        lastLockedSessionId = null
        activeSessionTimestamp = 0L
        currentLockedWeightKg = 0.0
        sessionInterrupted = false
        sessionCommitted = false
        stepOnTimeMs = 0L
        lastWeightZeroMs = 0L
        pendingSaveMeasurement = null
        pendingSaveMember = null
        _uiState.update {
            it.copy(
                currentMeasurement = null,
                liveWeightKg = 0.0,
                impedanceOhm = 0.0,
                isStable = false,
                showSaveConfirmAlert = false,
                saveConfirmDiffKg = 0.0
            )
        }
    }

    /**
     * 检查系统蓝牙与定位服务开关状态，并刷新 UI 状态。
     */
    fun checkBluetoothAndLocationState() {
        val btEnabled = bleClient.isBluetoothEnabled()
        val locEnabled = bleClient.isLocationEnabled()
        _uiState.update {
            it.copy(
                isBluetoothEnabled = btEnabled,
                isLocationEnabled = locEnabled
            )
        }
    }

    /**
     * 启动手动配对发现扫描流程。
     * 进入发现模式，收集附近所有候选体脂秤设备，等待用户手动点击选择。
     */
    fun startPairingScan() {
        AppLogger.i(TAG, "启动手动配对扫描流程")
        checkBluetoothAndLocationState()
        if (!bleClient.isBluetoothEnabled()) {
            AppLogger.w(TAG, "系统蓝牙未开启，跳过配对扫描")
            return
        }
        resetMeasurementUi()
        _uiState.update { it.copy(discoveredScales = emptyList()) }
        bleClient.startPairingScan()
        phicommS7Manager?.startListening()
    }

    /**
     * 用户手动选择设备，连接并记住该设备。
     *
     * @param device 用户在发现列表中点击选中的秤
     */
    fun pairAndConnectDevice(device: BleScaleClient.DiscoveredScaleDevice) {
        AppLogger.i(TAG, "用户确认连接并记住设备: ${device.name} [${device.address}]")
        viewModelScope.launch {
            preferenceManager?.savePairedDevice(device.address, device.name)
        }
        // 界面立即同步更新已绑定设备信息，消除 DataStore 异步落库延迟引起的界面闪烁
        _uiState.update {
            it.copy(
                pairedDeviceMac = device.address,
                pairedDeviceName = device.name,
                isDeviceRemembered = true
            )
        }
        if (device.isWifiScale) {
            // Wi-Fi 局域网设备不需要且无法建立 BLE GATT 连接
            bleClient.lastPairedMac = device.address
            _uiState.update {
                it.copy(
                    connection = BleScaleClient.ConnectionState.CONNECTED
                )
            }
        } else {
            bleClient.manualConnect(device)
        }
    }

    /**
     * 解除当前已记住的设备并断开连接。
     */
    fun forgetDevice() {
        AppLogger.i(TAG, "用户解除当前绑定的设备")
        viewModelScope.launch {
            preferenceManager?.clearPairedMac()
        }
        lastPhicommReceiptTimeMs = 0L
        lastPhicommTimestampEpochMs = 0L
        lastPhicommWeightKg = 0.0
        bleClient.disconnectAndReset()
    }

    /**
     * 开始扫描 BLE 体脂秤设备并监听局域网斐讯 S7 Wi-Fi 设备。
     * 注意：若尚未记住任何设备，绝不盲连，保持 IDLE 状态等待用户手动配对。
     */
    fun startScanning() {
        AppLogger.i(TAG, "请求启动称重扫描...")
        checkBluetoothAndLocationState()
        if (!bleClient.isBluetoothEnabled()) {
            AppLogger.w(TAG, "系统蓝牙未开启，跳过自动连接扫描")
            return
        }
        resetMeasurementUi()

        // 确保退出配对扫描模式，切入常规称量监听流程
        bleClient.isPairingMode = false

        // 优先使用 bleClient.lastPairedMac，若空则尝试从 UI 状态恢复
        val targetMac = bleClient.lastPairedMac ?: _uiState.value.pairedDeviceMac
        if (targetMac.isNullOrEmpty()) {
            AppLogger.i(TAG, "尚未记住任何设备，不执行自动连接扫描，等待手动配对")
            return
        }
        bleClient.lastPairedMac = targetMac

        bleClient.startScan()
        phicommS7Manager?.startListening()
    }

    /**
     * 页面进入时的「待机扫描」：不需要用户点按钮，回到首页就开始找已绑定的秤。
     *
     * 只在前置状态干净时才启动，避免把正在进行的测量/已出的结果重置掉：
     * - 必须处于 IDLE（已经在扫描或已连接就什么都不做）
     * - 当前没有待保存的测量结果
     * - 已经记住了某台秤（没绑定过就不盲扫，交给用户去配对页）
     */
    fun ensureScanning() {
        val state = _uiState.value
        if (state.connection != BleScaleClient.ConnectionState.IDLE) return
        if (state.currentMeasurement != null) return
        val targetMac = bleClient.lastPairedMac ?: state.pairedDeviceMac
        if (targetMac.isNullOrEmpty()) return
        AppLogger.i(TAG, "进入首页，自动开始待机扫描")
        startScanning()
    }

    /**
     * 退出配对界面时停止配对扫描并重置配对模式。
     */
    fun stopPairingScan() {
        if (!bleClient.isPairingMode) return
        AppLogger.i(TAG, "退出配对模式，重置扫描状态")
        bleClient.stopScan()
        bleClient.isPairingMode = false
    }

    override fun onCleared() {
        super.onCleared()
        bleClient.stopScan()
        phicommS7Manager?.stopListening()
        clearSessionJob?.cancel()
        phicommInactivityJob?.cancel()
    }
}
