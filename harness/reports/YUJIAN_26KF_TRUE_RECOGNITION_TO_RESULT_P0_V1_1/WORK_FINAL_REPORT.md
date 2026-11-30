# Work P0 V1.1 — 最终执行报告

## 1. 总体结果

`PARTIAL`。生产代码整改、跨层审计、682 项 JVM 回归、精确 Tag Runner APK 构建及静态模型资产核验已完成。APK 和 Delivery ZIP 已发布到预发布 Release，并通过 Runner 与本地的远端重新下载、大小、SHA256 和逐字节核验。ZIP 首次生成的验证摘要含空字段；已先核验旧 ZIP SHA，再由修复流程生成并替换，当前 Release 中只有正确 APK 与 ZIP 两项资产。Main Android CI 运行 `46478686125` 成功；本轮没有运行 API 36 Emulator、真机、PixelCopy、视频视觉比较或 GPU 验收。

未完成的验收项是强制要求的 `RecognitionFullFlowOrchestrationIntegrationTest` 及其同一个生产 Consumer 上的 12 个负向用例。现有生产流程由 Compose/App Gate Consumer、Controller、SessionStore 与 Result Handoff Consumer 分散持有；没有可注入的单一生产 Orchestrator，Result Consumer 依赖 Android Main Looper。不能用绕过生产 Consumer 的拼装测试冒充完整链路，因此不报告 `CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`、设备通过或全链路接受。

## 2. Main 与 Tag

- 执行开始时远端 Main：`7c96f71777375bf8e399d47ffe75d2bb3b1d6e43`。它已高于任务文档所列已知基线 `385ffea33b77cbb40946d76cf3277da695b20ce4`。
- 产品代码提交：`18e1a2ff1043723d4466ef8f5ca504124a5ced33`。
- 产品提交 Parent：`73768d45b8b262420a968725421f80664b3e1081`。
- 产品代码所在 Main 检查点：`bb185c6936ed689f7b13696be847a22446e6135b`；之后仅添加 Release 工作流和交付状态记录，未再修改 App 生产源码。
- 产品代码推送：普通快进，远端由 `7c96f717` 前进到 `bb185c69`；无强推。
- Release 发布工作流及 ZIP provenance 修复的 Main 检查点：`8980ff79fb8d5cb62a57fba94820e2b2cef2b814`。
- Tag：`v2.4-r1-debug-18e1a2ff`，远端 peeled commit 已核验为产品代码提交 `18e1a2ff1043723d4466ef8f5ca504124a5ced33`。
- 产品提交之后的 `ff2571ca` 与 `bb185c69` 是报告/控制面检查点，不包含 App 生产源码变化。
- 最终工作区状态：待最终状态提交后核验。

## 3. F01–F12 历史问题

逐项根因状态、行为变化、测试和剩余未知项见同目录 `P0_F01_F12_CLOSURE_MATRIX.md`。本轮边界如下：

| 编号 | 当前证据分类 | 关键结论 |
|---|---|---|
| F01 | SOURCE_CODE_VERIFIED；局部 LOGIC_TEST_VERIFIED | 结果派发保留有界等待和顺序里程碑；缺少同一生产 Consumer 至 13.5 的全链路测试。 |
| F02 | ROOT_CAUSE_UNKNOWN；局部逻辑验证 | 绘制 Receipt 绑定 Attempt/Mask/Geometry/FishPath；没有设备像素证据，不能确认历史中断根因。 |
| F03 | SOURCE_CODE_VERIFIED；ROOT_CAUSE_UNKNOWN | 保留 Native 生命周期与 Poison Recovery；未验证 Native 内存根因或硬终止。 |
| F04 | SOURCE_CODE_VERIFIED | Decoder 前置依赖经源码审查；并行屏障/同一 Attempt Decoder 集成测试和真实设备执行未运行。 |
| F05 | SOURCE_CODE_VERIFIED；LOGIC_TEST_VERIFIED | 阶段查询不再提交 Mask 失败；Classifier 与 SlimSAM 终态分离、幂等及身份校验测试通过。 |
| F06 | SOURCE_CODE_VERIFIED；LOGIC_TEST_VERIFIED | FishPath 协调器覆盖 Prepare/Commit、补偿和陈旧身份；真实 Ledger 到 Controller/Store 的同流执行未验证。 |
| F07 | SOURCE_CODE_VERIFIED；LOGIC_TEST_VERIFIED | PHOTO 首帧、Processing Geometry、Anchor 顺序及早测量/过期身份测试通过；设备布局未运行。 |
| F08 | SOURCE_CODE_VERIFIED；LOGIC_TEST_VERIFIED | Return 投影消费原 FishPath 的路径身份和三段路径；真实 Result Host 绘制未运行。 |
| F09 | SOURCE_CODE_VERIFIED；局部 LOGIC_TEST_VERIFIED | 名称来自分类结果并要求 Glyph 绘制 Receipt；Android 字体路径和设备像素未验证。 |
| F10 | SOURCE_CODE_VERIFIED；局部 LOGIC_TEST_VERIFIED | 13.1–13.5 顺序和 ACK 单项契约通过；双端事件事务及完整 Consumer 链路未闭环验证。 |
| F11 | 局部 SOURCE_CODE_VERIFIED | Gate/Path 陈旧 Attempt 被拒绝；要求的五轮成功/换图/失败/超时/成功隔离场景未运行。 |
| F12 | SOURCE_CODE_VERIFIED；LOGIC_TEST_VERIFIED | JVM Evidence ZIP 的 Manifest、Hash、CRC、损坏/降级场景通过；真机导出与用户证据 ZIP 未验证。 |

没有把 `ROOT_CAUSE_UNKNOWN` 改写成设备复现结论。任务附件中的视频与 Evidence ZIP 不在工作区，所给 SHA 未独立核验。

## 4. 跨层架构审计

完整节点、Producer/Consumer、状态 Owner、身份键、Gate、Receipt、Deadline、Failure、Recovery 和 Evidence 见 `P0_CROSS_LAYER_CALL_GRAPH.md`、`P0_GATE_DEPENDENCY_GRAPH.mmd`、`P0_EVENT_IDENTITY_MATRIX.csv`。

源码追踪覆盖入口 `YujianApp.kt`、`RecognizingScreen`、`RecognitionSceneAnimationController`、`RecognitionGateDeadlineTracker`、FishPath/Mask/Contour 管线、`RecognitionRevealSessionStore`、`RecognitionResultRuntime` 与 `RecognitionResultHandoffConsumer`。P0-A 的早到 ORB Anchor 可缓存并在 Gate Arm 后以独立接受时间复核；P0-B 的 Stage 查询是纯查询，SlimSAM 终态由显式终态提交。FishPath 双端协调器具备第二端失败补偿测试。

尚有重要架构缺口：Controller Result Event 提交与 Store 提交并非由单一事务封装，且没有本轮证明 Store 拒绝时 Controller 侧能够完整回滚；Compose/App 到 Result Consumer 的完整编排也没有同一个可测试生产 Orchestrator。因此本节是源码审计与局部逻辑验证，不等于全业务闭环通过。

## 5. 业务链路状态

| 环节 | 源码/逻辑证据 | 状态 |
|---|---|---|
| Detector | 模型身份与资产静态核验；Main 缺少 Detector golden fixture | 静态资产通过；golden 未运行 |
| Classifier | 真实 TFLite SHA、Tensor 绑定、Top1 身份契约 | 静态资产/契约通过；设备推理未运行 |
| Vision Encoder | 真实 SlimSAM 资产 SHA/大小核验，保留生命周期保护 | 静态资产通过；Native 运行未验证 |
| Decoder | 前置依赖源码审查 | 全流集成和设备执行未运行 |
| Mask | 独立终态、幂等和 Attempt 归属测试 | 局部逻辑通过；真实推理未运行 |
| Contour | Trusted Mask 与 Geometry/Receipt 身份检查 | 契约通过；设备绘制未运行 |
| PStar | 来源和路径绑定契约 | 局部契约通过；本轮未执行设备路径生产 |
| FishPath | 双端协调器 Prepare/Commit/补偿/陈旧身份用例 | 协调器逻辑通过；真实生产同流未运行 |
| Fish Draw A/B/C | 实际 Canvas Receipt 绑定与顺序契约 | 局部契约通过；真实帧与像素未验证 |
| Fish Stability / Gold | 保留 Stage09 1000ms 窗口和身份约束 | 完整中断重置集成用例未运行 |
| Orb Return | 消费 Stage05 原始 FishPath 身份/三段路径 | 契约测试通过；真实渲染未运行 |
| Orb Dissolve | 源码审计 | 全链路同一 Consumer 用例未运行 |
| Glyph | 分类标签到真实字体路径和 Receipt 的契约 | JVM 契约通过；字体 Renderer/像素未验证 |
| NAME_STABLE | 里程碑次序契约 | 单项通过；同 Attempt 全流未运行 |
| PHOTO_SETTLE | Result Geometry 契约 | 单项通过；设备连续几何未运行 |
| RESULT_HANDOFF | Handoff/ACK/顺序契约 | 单项通过；双端事务完整性缺口仍在 |
| RESULT_INFO_ARRIVAL | Result 信息 Receipt 契约 | 单项通过；设备可见性未运行 |
| RESULT_SCENE_STABLE | 最终稳定状态契约 | 完整生产编排测试未运行，不能报告通过 |

## 6. 测试与构建

- 历史基线：677/677，仅作对照。本轮重新执行后为 682 项通过、0 失败、0 错误、0 跳过；没有删除、Skip 或降低历史断言。完整模块数量和命令见 `UNIT_TEST_REPORT.md`。
- Python 模型资产合同测试：7/7 通过。
- ORB Anchor/Gate、Mask Stage 纯查询、FishPath 协调器、Result 单项契约、Evidence ZIP 导出器的列举用例通过；细节见 `FULL_FLOW_LOGIC_TEST_REPORT.md`。
- 强制 `RecognitionFullFlowOrchestrationIntegrationTest`：未实现/未运行；12 个同 Consumer 负向全流用例未完成。此项是 PARTIAL 的主要原因。
- GitHub Actions Main 运行：`46478686125`，Exact Main `bb185c6936ed689f7b13696be847a22446e6135b`，结论 `success`：<https://github.com/pan277942135/Yujian_App/actions/runs/46478686125>。
- CI 的单元测试、AndroidTest APK 编译、APK 打包/资产核验、Android Lint 和 Release Kotlin 编译均成功。API36 预检、API36 smoke、设备 runtime、可视化和 physical handoff jobs 均为 `skipped`，没有将 Skip 报告为通过。
- Main Debug Actions Artifact：`YuJian-debug-bb185c6936ed689f7b13696be847a22446e6135b-MODEL_CROP_M1_v0.2`，Actions Artifact 压缩包大小 `196027289` bytes。通过 `gh run download` 读取时，GitHub 签名 Artifact 下载返回 `Forbidden`；因此未读取该包内 APK 的大小、哈希，也不把它当作 Release APK。

## 7. Debug APK 与 GitHub 交付

- 本地构建：`:app:assembleDebug` 成功，Temurin JDK 17.0.21.1、Gradle 9.3.1、SDK Build Tools 35.0.0；构建自产品源码 SHA `18e1a2ff1043723d4466ef8f5ca504124a5ced33`。
- 本地 APK SHA256：`ec8a836435915fa9bc2865e98586359f79ed196a72ce69d3c3c23ee8422201b0`。
- 大小：`200503176` bytes。
- Package：`com.yujian.ai.uiv2`；versionCode `6`；versionName `2.3.3-orb-wake-v1.1-20261103`。
- Debug 签名证书 SHA256：`4fcea5e06af643972fb2f5c5af5293523d89080ad1194d6068d26ceb5701a2c6`；APK v2 签名核验通过。
- APK 结构、YOLOX/TFLite/SlimSAM 资产身份/哈希、分类 Tensor 绑定、模型 Release Snapshot、APK 模型 Trace 均通过；详见 `APK_BUILD_INFO.txt` 与 `MODEL_ASSET_MANIFEST.json`。
- Release 页面：`https://github.com/pan277942135/Yujian_App/releases/tag/v2.4-r1-debug-18e1a2ff`（可读，列有 APK 与 ZIP 两项资产）。
- Release APK：`YuJian_P0_V1.1_26KF_Debug_18e1a2ff.apk`，`200030771` bytes，SHA256 `b85c308af068c9f0c49dce858be54c539c88dfc9e90c9650517cbfb6baa0f2c3`。
- Release ZIP：`YuJian_P0_V1.1_26KF_Delivery_18e1a2ff.zip`，`195888836` bytes，SHA256 `893a1e1d38fc5bb194a15d7e403b96d591c58deda53f3fbc9934e693be644eb5`。
- APK 直链：`https://github.com/pan277942135/Yujian_App/releases/download/v2.4-r1-debug-18e1a2ff/YuJian_P0_V1.1_26KF_Debug_18e1a2ff.apk`。
- ZIP 直链：`https://github.com/pan277942135/Yujian_App/releases/download/v2.4-r1-debug-18e1a2ff/YuJian_P0_V1.1_26KF_Delivery_18e1a2ff.zip`。
- 发布构建 Run `46489244357` 与 ZIP provenance 修复 Run `46491432449` 均成功。两个资产通过 Release API digest/大小核验、Runner 回下载验证和本地重新下载核验；ZIP 内 `SHA256SUMS.txt` 的 16 项全部通过，内含 APK 与 Release APK 完全一致。首次 Actions artifact 的独立下载曾返回 `Forbidden`；未把该 artifact 当作 Release APK 使用。

## 8. Evidence 与设备边界

`RecognitionEvidenceZipExporterTest` 覆盖本地 JVM fixture 的 Manifest、SHA、CRC、不可用文件标注、损坏拒绝和失败场景导出；报告见 `EVIDENCE_EXPORT_TEST_REPORT.md`。本轮没有生成真实 Huawei Attempt Evidence，也没有验证任务附件 ZIP 的哈希。

未执行：HUAWEI CMS-AL20 / Android 16 真机、真实模型推理、Decoder 设备执行、Native 硬终止、GPU/Canvas 像素、PixelCopy、五轮稳定性、API36 Emulator、视频验收、真机 Evidence 导出。

## 9. 结论及真机观察项

1. 已整改 P0-A ORB Anchor 早测量与 Gate 接受时间分离，以及 P0-B 阶段查询误提交 Mask 终态；新增了 Gate 身份/时间、Mask 终态、FishPath 补偿等逻辑覆盖。
2. 已验证 FishPath 协调器、Contour/Mask/Glyph/Result 单项契约和 Evidence ZIP Helper；尚未把生产入口至 Result Consumer 的所有模块在一个真实生产编排测试中闭合。
3. 当前结果是源码审计、JVM 局部逻辑和静态 APK 模型资产证据，不是设备全流通过。
4. 用户真机测试重点观察 `PHOTO_FIRST_FRAME_PRESENTED`、`ORB_ANCHOR` 的 measured/accepted/gate 时间、Mask terminal owner/state、Decoder 输入身份、`PATH_BIND_ACCEPTED`、Contour A/B/C Render Receipt、1000ms 稳定窗口、原 FishPath Return 身份、真实 Glyph Path/Draw Receipt，以及 13.1–13.5 每项 ACK/Geometry/稳定 Receipt；保存 FIRST_FAILURE 与完整 Evidence ZIP。
5. Release Tag `v2.4-r1-debug-18e1a2ff` 指向产品代码提交 `18e1a2ff1043723d4466ef8f5ca504124a5ced33`。Release APK 与 ZIP 的最终 SHA、大小和远端重新下载结论见本节与 `RELEASE_VERIFICATION.md`；ZIP 自身 SHA 存放在 Release 元数据、Release Notes 和 Work State，不写入 ZIP 内以避免自引用。

<!-- RELEASE_ASSET_VERIFICATION_BEGIN -->
Release APK `YuJian_P0_V1.1_26KF_Debug_18e1a2ff.apk`: 200030771 bytes; SHA256 `b85c308af068c9f0c49dce858be54c539c88dfc9e90c9650517cbfb6baa0f2c3`. Release ZIP `YuJian_P0_V1.1_26KF_Delivery_18e1a2ff.zip`: 195888836 bytes; SHA256 `893a1e1d38fc5bb194a15d7e403b96d591c58deda53f3fbc9934e693be644eb5`. Release URL: `https://github.com/pan277942135/Yujian_App/releases/tag/v2.4-r1-debug-18e1a2ff`. Both assets were independently downloaded from GitHub and matched the GitHub API digests, sizes, and local bytes. Publisher run `46489244357`; ZIP repair/verification run `46491432449`. Status remains `PARTIAL` because the full-flow integration test and twelve same-consumer negative cases are not implemented or run.
<!-- RELEASE_ASSET_VERIFICATION_END -->

