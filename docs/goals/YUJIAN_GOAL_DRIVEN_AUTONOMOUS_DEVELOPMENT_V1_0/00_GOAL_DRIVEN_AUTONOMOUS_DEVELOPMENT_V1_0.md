# Yujian_App｜Goal-Driven Autonomous Development V1.0
## AI 鱼获识别产品完整交付总目标

**Goal ID：** `YUJIAN_APP_GOAL_DRIVEN_AUTONOMOUS_DEVELOPMENT_V1_0`  
**Version：** 1.0  
**Repository：** `pan277942135/Yujian_App`  
**Canonical branch：** `main`  
**Goal type：** Long-term product objective + bounded autonomous engineering authorization  
**Document authority：** Goal-level authority only; not a Control Plane entrypoint  
**Lifecycle rule：** Committing this document does not activate the Goal. Activation requires post-document Admission, a Main-owned state transition, and a second Admission.

---

## 0. Purpose and non-negotiable authority boundary

本 Goal 的唯一目的，是让 Codex 在既有工程、产品合同、模型资产和控制面约束内，持续自主完成渔见 AI 的真实鱼获识别产品，而不是每一轮只完成一个孤立 Work、生成一份计划或交付一个未经完整验收的 APK。

本文件只冻结以下六项：

1. 产品最终目标。
2. 现有技术架构和资产边界。
3. 必须保留的业务合同。
4. 产品验收标准。
5. Codex 自主开发权限。
6. 持续开发和自主纠错机制。

**本文件不建立第二套控制面，不替代任何现有权威，也不授权绕过现有 Gate。**

权威边界如下：

- **研发流程唯一入口：** `main:CONTROL_PLANE_REGISTRY.yaml`。
- **启动规则：** `AGENTS.md`。
- **现有六层 Control Plane：** Project Master State、Feature Matrix、Phase/Task State Machine、Unified Contract、Evidence Gate、Automatic Recovery。
- **产品/视觉/Runtime 领域合同：** 以 Main 上现有冻结合同原文为准。
- **当前执行状态：** `PROJECT_MASTER_STATE.yaml`、`WORK_EXECUTION_STATE.json` 和 `harness/build-log.md`。
- **本 Goal：** 只定义更高层的长期产品目标和 Codex 在现有权威内的自主执行授权。

任何冲突都必须停止并回到对应权威解决。不得以本 Goal 为理由修改、降低或绕过已有冻结合同。

---

# 1. 产品最终目标

## 1.1 最终交付定义

交付一款真正可供钓友使用的 Android AI 鱼获识别产品：

用户拍摄或选择真实鱼获照片后，系统使用已经入库的真实模型完成鱼种识别、鱼体分割和轮廓生成，正确展示真实鱼体与中文鱼种名称，完成结果页交接，并允许用户按业务流程保存鱼获记录。

目标业务链：

```text
真实拍照 / 选择照片
        ↓
原图身份建立 / RecognitionSession / Attempt
        ↓
YOLOX Detector 真实检测
        ↓
Detector Accepted / 身份与数据校验
        ↓
       并行执行
      ↙         ↘
TFLite Classifier  SlimSAM Vision Encoder
      ↓                  ↓
真实鱼种结果           Embedding
                         ↓
                    Prompt / Decoder
                         ↓
                    真实 Mask
      ↘                  ↙
       Mask / Contour / P* / FishPath
                    ↓
              真实鱼体绘制
                    ↓
             鱼体稳定 1000ms
                    ↓
          Orb Return / Orb 解体
                    ↓
          真实中文 Glyph 凝字揭晓
                    ↓
           RecognitionResultSnapshot
                    ↓
             Result Handoff
                    ↓
             Result 页面稳定
                    ↓
             用户按需保存鱼获
```

Classifier 与 Vision Encoder 必须在 Detector 被正式接受后并行启动；Decoder 必须等待真实 Embedding、Prompt、Session 和 Attempt 身份条件成立。并行关系必须由真实时间戳证明，不能用两个串行任务或模拟状态冒充。

鱼种中文名称必须来自当前照片、当前 Attempt 的真实分类器输出。鱼体绘制稳定 1000ms 后才按冻结业务合同揭晓名称；不能使用固定中文、随机名称、历史名称或演示文本代替模型输出。

## 1.2 产品不是演示工程

以下情况均不构成产品完成：

- 使用固定 BBox、固定 Mask、固定 Contour 或固定 FishPath。
- 以模拟模型输出、随机鱼种、固定中文名称代替真实推理。
- 只展示鱼类百科、标准鱼图片或预制动画，却没有识别用户真实照片。
- 只完成 Detector 或 Classifier，却没有正确处理分割、结果数据和页面交接。
- 只完成代码编译、单元测试或 APK 构建，却没有取得对应层级的验收证据。
- 通过隐藏错误、跳过 Gate、放宽阈值或延长超时制造表面成功。

## 1.3 三种合法结果交付模式必须区分

| 模式 | 业务含义 | 必须满足 |
|---|---|---|
| `FULL_REVEAL` | 完整鱼体识别与视觉揭晓 | 真实模型结果、可信 Mask、Contour/P*、FishPath、完整视觉与 Result 交接 |
| `ORB_ONLY` | 合同允许的 Orb-only 降级路径 | 按既有合同满足降级条件；不得伪造 Mask、Contour 或 FishPath |
| `STATIC_RESULT` | 合法静态识别结果 | 真实分类结果、合法 Snapshot、正确名称、Result 导航与展示；不得等待不适用的 FULL 专属 Gate |

`FAILURE / CANCEL / TIMEOUT` 是独立终态，必须保留真实失败原因，并保证旧 Attempt 不污染新照片。

**STATIC_RESULT 不等于 ORB_ONLY。** 任何结果模式都不得通过伪造另一种模式的状态来通过验收。

## 1.4 实施优先级

采用“真实业务功能优先、视觉表现随后收敛”的推进顺序：

1. 先保证真实模型推理、身份传递、Mask/Contour/FishPath 和结果数据完整。
2. 再保证三种结果交付模式、导航、Result 页面和异常/取消/重试闭环。
3. 在真实业务数据成立的基础上完成 Orb、WaterLight、鱼体绘制、Glyph 和 Result 的冻结视觉效果。
4. 最后完成真实设备稳定性、性能、视觉和完整交付验收。

该顺序不代表删除、放宽或跳过任何已经冻结的视觉合同；当前 V1.3 Work 的既定范围和 Gate 仍然有效。

---

# 2. 现有技术架构和资产边界

## 2.1 唯一产品工程

- 唯一产品仓库：`pan277942135/Yujian_App`。
- 唯一可写开发线：`main`。
- 不另建独立 Demo 作为产品交付目标。
- 已有 Demo 或历史工程只可作为经确认的只读复用来源；最终实现、测试、状态和交付必须归入 Yujian_App。
- 不得为了方便绕开 Main、当前 Control Plane 或现有动态状态。

## 2.2 现有模块职责边界

以最新 Main 的实际源码为准，以下是当前架构责任地图，不是允许重建模块的授权：

| 模块 | 现有职责 |
|---|---|
| `application-core` | Detector、Classifier、SlimSAM Runtime、真实模型 IO、Session 与 Native 生命周期 |
| `recognition-runtime` | Recognition Orchestration、Scene Controller、Gate Deadline、Path Binding、业务时序 |
| `recognition-ui` | 识别页面、Decision Gate、Session Store、真实业务事件与 UI 消费 |
| `waterlight-renderer` | 生产 GPU 水光、鱼体路径、Gold、Orb 相关绘制 |
| `recognition-result-components` | Result 子阶段、Milestone、几何与交接组件 |
| `recognition-result-ui` | Result Host、Result 页面、Result Runtime 和可见性收据 |
| `app` | 应用入口、Navigation、Attempt/Session 接缝和模块装配 |

必须复用现有生产实现。禁止重新创建第二套 Model Runtime、Orchestrator、SceneClock、Scene Controller、FishPath Runtime、Result Runtime、Session Store 或 Evidence 系统。

上述模块名或类名若在最新 Main 已有合法演进，以当前源码和 Unified Contract 为准；不得根据旧行号或旧聊天摘要猜测实现。

## 2.3 模型与推理资产边界

现有模型资产是产品核心资产，必须保留其来源、身份、哈希、输入输出和预处理语义。

- Detector：现有 YOLOX/ONNX 生产模型。
- Classifier：现有 TFLite 生产分类器及其官方类别映射。
- Segmentation：现有 SlimSAM Vision Encoder、Decoder 和 Mask Decoder 资产。
- Runtime：现有 ONNX Runtime / TensorFlow Lite 调用与生命周期实现。

具体文件、版本、完整 SHA-256、Tensor 名称、类型、Shape、Crop、Normalization、Padding、NMS 和 Postprocess 参数，以 Main 上的模型资产清单、真实模型文件和对应冻结合同为准。

已知 Classifier 资产身份必须继续核对并保持：

- Classifier v0.2 模型 SHA-256：`29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18`。
- 当前真实 FlatBuffer Tensor 名称映射必须按已登记合同使用：逻辑输入/输出名称与实际运行名称不得混淆。
- H23/R09 的历史 Tensor Binding 问题和修复证据必须保留；源码修复或元数据检查 PASS 不等于当前 API36 真实 Interpreter 推理 PASS。

资产保护规则：

1. 禁止擅自替换、重新训练、量化、裁剪、重命名或删除现有生产模型。
2. 禁止修改模型 SHA、Tensor Contract、预处理、后处理、阈值、输入尺寸或类别映射来规避失败。
3. 禁止使用旧模型输出、缓存 Mask 或其他照片的 Embedding 充当当前 Attempt 结果。
4. 禁止仅凭文件名判断模型正确；必须验证实际文件 SHA 和模型元数据。
5. 模型变更必须先获得用户明确批准，再通过对应模型合同和控制面流程完成版本化变更。

## 2.4 数据、身份与资产边界

- 原始照片身份必须稳定；照片、Session、Attempt、Model、Mask、Contour、P*、FishPath、Snapshot 和 Evidence 必须可追踪。
- 原始照片、标准鱼知识资产和用户 Fish Portrait/鱼获资产属于不同业务身份，不得混用。
- 鱼获记录、Fish Knowledge API、现有数据表、字段和资产关系优先复用；禁止无批准创建重复资产体系、平行表或 `fish_asset_v2`，也不得擅自删除旧字段或旧逻辑。
- 不得通过重新编码、换图或替换照片破坏 PhotoIdentity。
- 公开仓库只存必要的代码、合同、哈希、脱敏诊断摘要和证据索引；用户真实照片、私有视频、原始 Evidence ZIP、凭据和个人信息不得未经明确授权公开上传。

## 2.5 云服务与运行成本边界

端侧真实识别能力是核心产品能力。不得擅自开启 GCP 计费、引入新的付费云依赖，或把原本可端侧完成的核心识别链路强制迁移到云端。

现有 Backend/API/云端资产与数据架构应继续按既有合同使用。任何付费资源、云端数据流或隐私边界变化都必须先获得用户批准。

---

# 3. 必须保留的业务合同

本节只列出必须保持的业务不变量。具体实现、字段和 Gate 以对应冻结合同原文为准。

## 3.1 Recognition Identity 与数据一致性

同一次业务 Attempt 必须保持：

- RecognitionSession Identity；
- Attempt Identity；
- PhotoIdentity / 原图 SHA；
- Detector Result Identity；
- Classifier Result Identity；
- Encoder Embedding Identity；
- Decoder / Mask Identity；
- Contour / P* / FishPath Identity；
- ResultSnapshot Identity；
- Renderer / Frame / Evidence Identity。

任何旧 Attempt、旧照片、迟到回调、重复 Native 结果或不匹配模型结果都不得覆盖当前 Attempt。

## 3.2 模型执行合同

- Detector 被接受后才允许分发后续模型分支。
- Classifier 和 Vision Encoder 按同一 Attempt 并行执行。
- Decoder 必须等待真实 Embedding、Prompt 和 Decoder Session READY。
- 每个模型分支拥有独立状态、真实输入输出 Receipt、时钟和失败分类。
- Cancellation 请求不等于 Native 调用已经返回。
- Session、Tensor、Embedding、Buffer、Bitmap 和 Lease 必须在真实生命周期安全后释放。
- Embedding single-flight、Session 所有权、Native Run Return 和 Session Poison 状态必须按现有合同处理。
- 模型结果必须由真实推理产生；不得通过 `modelStatus=READY` 或手动事件伪造成功。

## 3.3 13 Stage / 6000ms 时间合同

正式 SceneClock 从照片稳定第一帧 `PHOTO_FIRST_FRAME_PRESENTED` 开始。以下 13 个主 Stage 的主动呈现预算合计 6000ms：

| Stage | ID | 时长 |
|---:|---|---:|
| 01 | PHOTO_STABLE | 0ms |
| 02 | ORB_WAKE | 350ms |
| 03 | ORB_RELEASE | 600ms |
| 04 | PERIMETER_ARRIVAL | 125ms |
| 05 | PATH_TO_FISH | 125ms |
| 06 | CONTOUR_A | 450ms |
| 07 | CONTOUR_B | 450ms |
| 08 | CONTOUR_C | 450ms |
| 09 | FISH_GOLD_PEAK / 鱼体稳定 | 1000ms |
| 10 | ORB_RETURN | 350ms |
| 11 | ORB_TO_NAME | 850ms |
| 12 | GLYPH_REVEAL | 800ms |
| 13 | RESIDUE_SETTLE / RESULT_HANDOFF | 450ms |
| | **总计** | **6000ms** |

模型依赖等待上限为每次 Attempt 60000ms。该值是超时边界，不是正常推理目标，也不是允许重置或续命的预算。

非模型 Gate、AUTO 阻塞区间和 PixelCopy 截图期限遵守现有 Non-model Gate Deadline Policy：单 Gate 最大 3000ms、AUTO 非模型 Gate 阻塞区间并集最大 10000ms、PixelCopy 独立期限 1500ms。不得通过重试续命或让 Evidence 阻塞业务。

## 3.4 26KF 与 Orb / WaterLight 视觉合同

- KF00–KF25 共 26 个固定检查点，每个 Attempt 必须输出完整的 26 行状态矩阵。
- 状态矩阵完整不等于所有分支都必须伪造 26 帧 CAPTURED；不适用帧必须明确标记 `NOT_APPLICABLE`，未到达或失败必须保留真实状态。
- Resident 身份固定为 `G01 / G02 / A01 / A02 / C01` 五条。
- 五条 Resident 不代表 Task Energy 固定为五条；Task Energy 数量、几何和运动由冻结源图与现有合同决定。
- KF06–KF10 的鱼体外围、Mask、Contour、P* 和 FishPath 必须来自当前真实 Attempt。
- 禁止固定 BBox、固定鱼体轮廓、雷达线/HUD、霓虹矩形、伪 Render Receipt 或固定鱼种文字。
- Orb 必须复用真实内核、材质、内部流体、折射、自转和 Resident；Orb 解体到中文 Glyph 必须有真实 Source→Target 粒子/字形数据与 Render Receipt。
- Result 的 13.1–13.5 是同一主时间线内的五个有序子阶段，不得另建 Stage14–18 或第二套 SceneClock。

## 3.5 Result Snapshot 与 Handoff

- ResultSnapshot 必须 commit-once。
- Photo、Classifier、Mask、Contour、P*、FishPath 和结果名称必须保持同一 Attempt 身份。
- Controller 与 Store 的路径绑定必须满足现有双端合同。
- Result Geometry、Hero Raster、GPU Render Geometry 和 PixelCopy Screen Geometry 必须区分。
- Result Host 预挂载/测量不等于可见 Scene 所有权转移。
- 13.1–13.5 按 `NAME_STABLE → PHOTO_SETTLE → RESULT_SCENE_HANDOFF → RESULT_INFO_ARRIVAL → RESULT_SCENE_STABLE` 顺序完成。
- 不得以 `progress=1.0`、Compose 重组、Stage EXITED 或假 ACK 替代真实呈现与交接收据。

## 3.6 六份核心冻结合同

以下文件在 Main 上作为领域合同原文，Codex 必须读取并遵守：

1. [Recognition Runtime Contract](../../contracts/yujian-ai-v2/02_RECOGNITION_RUNTIME_CONTRACT_V1.md)
2. [Recognition Result Snapshot Contract](../../contracts/yujian-ai-v2/03_RECOGNITION_RESULT_SNAPSHOT_CONTRACT_V1.md)
3. [Reveal Timeline Contract](../../contracts/yujian-ai-v2/04_REVEAL_TIMELINE_CONTRACT_V1.md)
4. [Orb-to-Glyph Rendering Contract](../../contracts/yujian-ai-v2/05_ORB_TO_GLYPH_RENDERING_CONTRACT_V1.md)
5. [Result Handoff Contract](../../contracts/yujian-ai-v2/06_RESULT_HANDOFF_CONTRACT_V1.md)
6. [Runtime Evidence Contract](../../contracts/yujian-ai-v2/07_RUNTIME_EVIDENCE_CONTRACT_V1.md)

辅助合同：

- [Cross-contract Review](../../contracts/yujian-ai-v2/01_CROSS_CONTRACT_REVIEW.md)
- [Non-model Gate Deadline Policy](../../contracts/yujian-ai-v2/12_NON_MODEL_GATE_DEADLINE_POLICY_V1.md)

任何合同变更必须通过现有 Main-first Control Plane Change Sync，获得用户明确批准并完成受影响层的同步与 Admission。Goal 本身不构成合同变更授权。

---

# 4. 产品验收标准

## 4.1 分层验收，不得以低层 PASS 替代高层 PASS

| 验收层 | 必须证明 | 不可替代项 |
|---|---|---|
| Source / Admission | Main、六层控制面、动态状态、合同绑定有效 | 旧 Run 或其他 SHA 的 PASS |
| Build | 当前 Exact-HEAD 可构建 | 单元测试或历史 APK |
| Model | 当前模型资产、真实推理、Tensor/Identity/Receipt 正确 | Mock、Stub、固定输出 |
| Business Flow | Detector→Classifier/Encoder→Decoder→Mask→Result 真实闭环 | 局部模块 PASS |
| Result | 三种结果模式合法，Snapshot commit-once，Handoff 完整 | 只显示页面或只触发导航 |
| Runtime / Native | Android 实际运行、取消/重试、Native Return、Lease、内存和稳定性证据 | 宿主机单测、静态分析 |
| Visual / Motion | 真实 GPU/PixelCopy 帧与冻结源图量化对照 | 手工截图、设计预览、变量状态 |
| Evidence | ZIP 完整、可导出、可独立校验，文件/事件/Hash 连续 | 文件存在但不可读或不完整 |
| Delivery | APK、内部 build SHA、Artifact SHA256、APK SHA256、Exact-HEAD CI 一致 | 仅有 APK 链接 |
| Device Acceptance | 用户指定真实设备完成业务与视觉验收 | 模拟器或云端结果冒充真机 |

## 4.2 必须覆盖的业务用例

至少覆盖：

1. 高置信度真实鱼种识别与 FULL_REVEAL。
2. 中/低置信度合法 STATIC_RESULT。
3. 合同允许的 ORB_ONLY 降级。
4. 无鱼、无效照片、检测失败。
5. Classifier 失败、Encoder 失败、Decoder 失败、Mask 失败。
6. 模型超时、取消、Native Run 未返回、Session Poison。
7. 连续识别、换图、重复点击、重复回调、迟到回调和乱序事件。
8. PhotoIdentity、AttemptIdentity、Mask、Contour、P*、FishPath 和 Snapshot 身份不一致。
9. Result commit-once 冲突、重复提交、导航拒绝、Handoff 超时。
10. Evidence 导出失败、PixelCopy 失败、日志缺失和 ZIP 损坏。

高置信度与中/低置信度路径必须分别通过，不得只验收最容易成功的一条路径。

## 4.3 稳定性、性能和内存

- 当前 V1.3 合同要求的连续五轮稳定性必须完成；每轮均有独立 Attempt Identity 和真实证据。
- Native Heap、Java Heap、PSS、RSS、GPU Memory 必须分开记录，不能混为一个数值。
- 历史 Native Heap 约 2.47 GiB 风险不得被当作已解决；必须取得当前设备/Runtime 证据。
- 不允许 LMK、OOM、Native Crash 或未完成的资源释放被报告为 PASS。
- 无法取得某类 profiler 或设备数据时，必须明确标记 `NOT_RUN` / `INSTRUMENTATION_UNAVAILABLE`，不能推断通过。

## 4.4 视觉验收

视觉验收必须使用真实生产 GPU/PixelCopy 帧，对照冻结母版、独立参考图、资产 Manifest、ROI 和已批准容差。

每项量化结果必须记录来源资产 SHA、提取方法、参考值、实际值、容差权威、截图 SHA 和 Build SHA。

冻结源素材缺失、动态方向证据不足或容差尚未获批准时，必须标记 `REFERENCE_GAP` / `PENDING`；Codex 不得自行发明阈值或在失败后放宽容差。

## 4.5 APK 与 Evidence 交付

每个可交付检查点必须提供：

- Repository / Main SHA / parent SHA；
- GitHub Exact-HEAD CI Run；
- Build 与测试结果；
- APK Artifact ID、文件名、字节数；
- APK 内部 build SHA；
- APK 单文件 SHA-256；
- Delivery ZIP SHA-256、Manifest/CRC；
- Evidence ZIP 与其文件索引；
- 真实失败日志、模型 Trace、Stage/KF Trace、Result Trace；
- 未完成 Gate、未恢复来源和剩余风险。

APK 构建成功不等于产品完成。历史 APK 不得冒充最新 Main 的交付物。

## 4.6 最终 Goal 完成条件

只有同时满足以下条件，才允许将 Goal 标记为 `GOAL_ACHIEVED`：

1. 真实模型推理链路完整、稳定、身份正确。
2. FULL_REVEAL、STATIC_RESULT、ORB_ONLY 和失败/取消/超时分支均符合各自合同。
3. Mask、Contour、P*、FishPath、鱼体绘制和中文 Glyph 真实闭环。
4. 13 Stage、26KF 和 Result 13.1–13.5 的适用 Gate 全部取得真实证据。
5. ResultSnapshot、Result Handoff 和鱼获保存流程通过。
6. 连续五轮稳定性、Native 生命周期和内存验收通过。
7. 真实 GPU/PixelCopy 视觉验收达到冻结源图与批准容差。
8. 完整 Evidence ZIP 可导出、可独立校验。
9. Exact-HEAD CI、APK provenance 和 SHA-256 完整一致。
10. 用户指定真实设备的最终验收通过。
11. 无未关闭的、影响最终交付的 P0/P1 问题。
12. 所有历史未验证项和来源缺口均有明确关闭证据或经用户批准的不适用结论。

任一必要条件未满足时，Goal 只能保持 ACTIVE、BLOCKED 或 PENDING，不得标记 COMPLETE。

---

# 5. Codex 自主开发权限

## 5.1 授权范围

在现有 Control Plane Admission 通过、当前 Work 合同允许的范围内，Codex 被授权自主完成：

1. 读取最新 Main、全部相关代码、模型清单、合同、测试、日志和历史报告。
2. 自主分析当前产品状态、依赖关系、真实阻断点和下一优先级。
3. 自主制定分阶段实施计划，并根据证据动态调整任务顺序。
4. 自主选择符合现有架构的具体实现方案。
5. 复用现有代码、模型、资产、Renderer、Runtime 和测试设施。
6. 修改授权范围内的生产代码、测试、诊断和 Evidence 设施。
7. 运行基础测试、针对性测试、集成测试、构建、CI 和合同允许的 Runtime 验收。
8. 发现失败后分析根因、实施最小修复、复测并记录结果。
9. 生成 Debug APK、Delivery ZIP、日志和可核验交付物。
10. 按现有 Main-only 规则直接提交 Main，并在每轮结束后继续下一项可执行任务。
11. 更新现有动态状态、日志、Issue/Blocker 记录和证据索引。
12. 在不改变冻结合同的前提下，自主决定普通工程实现细节，不因每个常规代码选择反复等待用户批准。

**Codex 不应只输出建议或等待用户逐项分配小任务；应主动推进到下一个可执行 Gate，直到 Goal 完成或遇到明确外部阻断/必须由用户决策的事项。**

## 5.2 Main 与 Git 权限边界

- 唯一可写开发线是 `main`。
- 不创建产品开发分支，不创建产品 PR。
- 只允许普通 Fast-forward 提交和推送。
- 禁止 Force Push、Rebase、Reset 覆盖远端历史、改写历史或删除既有 Commit。
- 推送前必须刷新远端 Main，确认当前 HEAD、父 Commit、工作区和差异。
- 若远端 Main 发生未预期变化，立即停止写入并重新 SOURCE_LOCK；不得覆盖或猜测合并。
- 产品代码、测试、合同和动态 Work 状态按现有 Main-only 规则维护。
- 提交必须有明确范围、对应检查和可追踪 SHA。

## 5.3 明确禁止事项

Codex 不得：

- 删除、清空、重置或覆盖 V1.3、B010、B011 或其他历史问题。
- 擅自更换模型、修改模型 SHA、预处理、后处理、Tensor Contract 或阈值。
- 未经批准修改冻结产品合同、业务流程、视觉源图、验收阈值或数据/API/数据库合同。
- 新建平行架构或重复造已有模块。
- 通过 Mock、固定输出、假 Receipt、跳过测试、伪造日志或改写失败证据制造 PASS。
- 修改验收标准来迁就当前实现。
- 擅自开启 GCP 计费、发布正式版本、创建 Release/Tag 或执行不可逆外部操作。
- 将用户私有照片、视频、原始 Evidence、密钥或个人信息上传到公开仓库。
- 代替用户声称已完成其真实 HUAWEI 设备的物理验收。
- 为了激活 Goal 重建六层 Control Plane、另建一套状态机或第二个 Work 入口。

## 5.4 必须请求用户决策的事项

只有以下情况必须暂停并请求用户明确决定：

1. 需要改变产品最终目标、用户体验或冻结业务合同。
2. 需要替换模型、改变模型资产、输入规格、阈值或识别语义。
3. 需要改变 Backend/API/数据库/数据隐私边界。
4. 需要开启付费服务、产生新的外部成本或执行不可逆操作。
5. 需要公开原始用户数据或私有 Evidence。
6. 需要改变用户已经冻结的 Main/Git/发布权限。
7. 现有合同存在无法兼容的冲突，且没有被授权的非破坏性实现路径。
8. 真实设备或用户输入是继续验收的必要外部依赖。

普通工程实现、常规测试修复、日志补齐和不改变合同的内部重构，不属于必须反复询问用户的事项。

---

# 6. 持续开发和自主纠错机制

## 6.1 唯一持续循环

Codex 必须按以下循环持续推进：

```text
CONTROL_PLANE_ADMISSION
        ↓
SOURCE_LOCK / EXACT-HEAD
        ↓
读取动态状态 / 当前 Work / Blocker
        ↓
合同解析 / 依赖关系审查
        ↓
证据读取 / 失败复现 / 根因分析
        ↓
确定最高优先级可执行任务
        ↓
最小化生产代码修复
        ↓
针对性测试
        ↓
跨层测试 / 集成测试
        ↓
Build / APK / Evidence
        ↓
Exact-HEAD CI / SHA 验证
        ↓
更新 Main 动态状态和 Build Log
        ↓
独立审视本轮进展与剩余 Gate
        ↓
进入下一轮，直到 Goal 达成或外部阻断
```

每轮必须至少解决一个真实问题，或产生能被验证的根因定位、失败分类、复现测试或解除阻断的进展。仅增加代码行数、日志数量、测试数量或文档数量不构成有效进步。

## 6.2 根因分析规则

每个问题必须记录：

- Issue / Blocker ID；
- 受影响 Gate；
- 当前 Source SHA；
- 真实失败证据和时间线；
- Producer、Consumer、Identity、状态和依赖关系；
- Root Cause：`CONFIRMED / PARTIAL / HYPOTHESIS / REJECTED`；
- 最小修复及修改文件；
- 修复前失败用例；
- 修复后针对性与集成测试；
- 新 Source SHA；
- 仍未解决的风险。

错误码不是根因。单一报错不能直接升级为 CONFIRMED。失败证据必须追加保存，不能被后续成功覆盖。

## 6.3 有界自动修复与熔断

必须继续使用现有 `PHASE_TASK_STATE_MACHINE.yaml`、`failure_gate.py` 和渐进式研发验收规范。

现有预算不变：

- 每个 failing Gate 最多 2 次自动修复。
- 单 Gate 总尝试最多 3 次（初始尝试 + 最多 2 次修复）。
- 同一失败类别连续两轮没有可验证进步时提前停止。
- 不得通过更换 Task ID、分支、Source SHA 或工作区重置同一失败预算。
- 新根因必须有独立证据，不能将同一失败重新命名以规避熔断。

熔断后输出真实根因等级、已尝试修复、失败证据、剩余风险、解除条件和最小下一步。不得为了“持续自主开发”而无限重试、消耗预算或绕过安全条件。

## 6.4 状态、证据和恢复

- 动态状态继续写入现有 `PROJECT_MASTER_STATE.yaml` 与 `WORK_EXECUTION_STATE.json`。
- 观察历史继续追加到 `harness/build-log.md` 和对应报告目录。
- 不创建新的平行 Goal State、Work State 或 Control Plane。
- `PASS / FAIL / BLOCKED / NOT_RUN / NOT_CONFIRMED / HISTORICAL` 必须按现有状态协议使用。
- 所有结果必须绑定准确 Source SHA；SHA A 的 PASS 不能使 SHA B 自动 PASS。
- 中断后从 Main 的最新状态、最后日志和未完成 Gate 恢复，不依赖聊天记忆重建项目。
- 任何文档提交、状态提交或 Admission 结果都不能自动改变产品 Runtime 基线。

## 6.5 人机协作边界

| 角色 | 责任 |
|---|---|
| Codex | 源码分析、实施、基础测试、集成测试、构建、APK、日志、CI、动态状态和持续纠错 |
| 用户 / Product Owner | 产品决策、冻结合同批准、真实设备安装与视觉验收、设备日志和必要私有证据提供 |
| ChatGPT | 总体规划、技术方案、独立代码/证据审视、根因判断、下一轮 Work 指令和验收结论 |

Codex 可以执行其环境和权限允许的自动化设备测试，但不得把云端/模拟器结果冒充用户真实 HUAWEI CMS-AL20 的设备验收。用户真机测试结果必须作为独立证据回传并绑定 APK SHA。

## 6.6 持续推进的停止条件

Goal 激活后，Codex 不得因为某个 Work 完成、APK 已生成、CI 通过或一个阶段结束就自动终止长期开发。

只有以下状态可以结束当前自主执行循环：

- `GOAL_ACHIEVED`：所有最终验收条件均通过，并取得用户最终验收。
- `EXTERNAL_BLOCKED`：必要设备、私有证据、权限、认证或外部资源不可用；必须记录精确解除条件，并保留所有已完成进展。
- `USER_DECISION_REQUIRED`：存在必须由用户决定的产品/合同/成本/权限冲突。
- `SAFETY_STOP`：继续执行会违反安全、隐私、权限或不可逆操作边界。

阻断不等于目标取消。外部条件解除后，应从最新 Main 状态继续，而不是重新建立工程或重复已通过工作。

---

# 7. 与当前 V1.3 的关系及历史保护

本 Goal 是更高层的长期目标，不是 V1.3 的替代品，也不是关闭 V1.3 的理由。

当前活动 Work：

`YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`

V1.3 必须继续保留原有阶段、证据、Source SHA、历史提交、动态状态和未关闭问题。新 Goal 激活后，Codex 应首先按现有状态继续推进 V1.3 的未完成 Gate，不得另起一条产品开发线。

以下两个 P0 Blocker 必须保持独立、可追踪、append-only：

- **B010 — HISTORICAL_DEVICE_EVIDENCE：** 三份原始 V1.2 R1 Evidence ZIP 和 `299389.mp4` 尚未恢复。未取得原始文件、SHA 和来源证明前，不得宣称历史原始日志复盘或五轮历史证据验收完成。
- **B011 — API36_DEVICE_RUNTIME：** API36 AndroidTest packaging OOM 曾发生于 Run `46704451852`；Run `46752111001` 已证明修复后的 package/readback 成功，但物理任务仍未运行。Runs `46752111001`、`46753707577`、`46755274292` 均因 workflow_dispatch 输入条件未满足而跳过物理任务；有效调度仍待完成。

以上是 2026-12-02 文档准备时的状态快照。它不是动态状态的替代品。以后必须以 Main 上最新 `PROJECT_MASTER_STATE.yaml`、`WORK_EXECUTION_STATE.json` 和真实 Evidence 为准。Blocker 只能通过对应 Gate 的真实证据关闭。

---

# 8. Goal 生命周期和版本规则

Goal 的生命周期状态必须记录在现有 Main 动态状态体系中，不创建平行状态文件。

- `DOCUMENTED_PENDING_ADMISSION`：正文已提交，但后置 Admission 尚未通过。
- `GOAL_ACTIVE_AND_ADMITTED`：文档后置 Admission 通过、动态状态已激活、最终 Admission 再次通过。
- `ACTIVE`：已激活，仍持续开发。
- `EXTERNAL_BLOCKED`：目标保持有效，但被真实外部依赖阻断。
- `USER_DECISION_REQUIRED`：等待用户作出必须的决策。
- `GOAL_ACHIEVED`：所有最终验收条件通过并由用户确认。

任何 V1.1 或更高版本必须保留 V1.0 历史，明确变更内容、原因、影响、批准人和迁移规则；禁止覆盖历史版本或静默修改本文件的冻结内容。

**本 Goal 的最终成功不是“Goal 文件存在”或“Codex 已经开始运行”，而是 Yujian_App 的真实 AI 鱼获识别产品完整交付并通过最终验收。**
