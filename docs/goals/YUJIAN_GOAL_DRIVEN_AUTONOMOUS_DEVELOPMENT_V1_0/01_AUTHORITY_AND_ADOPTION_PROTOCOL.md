# Yujian_App｜Goal-Driven Autonomous Development V1.0
## 01｜权威关系、前置条件与正式采用流程

**Goal ID：** `YUJIAN_APP_GOAL_DRIVEN_AUTONOMOUS_DEVELOPMENT_V1_0`  
**Repository：** `pan277942135/Yujian_App`  
**Branch：** `main`  
**Document role：** Goal adoption protocol; not a Control Plane layer  
**Final adoption marker：** `GOAL_ACTIVE_AND_ADMITTED`

---

## 1. 权威关系：只建立目标层，不重建控制面

必须区分四种权威，不得让它们互相替代：

| 权威域 | 唯一权威 | 责任 |
|---|---|---|
| Work 流程与 Admission | `AGENTS.md` + `CONTROL_PLANE_REGISTRY.yaml` + 六层 Control Plane | 决定 Work 如何启动、解析合同、验收和恢复 |
| 产品/技术/视觉合同 | 六份 Runtime/Result/Timeline/Orb/Glyph/Evidence 合同、Feature Matrix、Unified Contract、设计源文件 | 决定产品行为、实现不变量和验收要求 |
| 长期产品与研发目标 | 本目录 `00_GOAL_DRIVEN_AUTONOMOUS_DEVELOPMENT_V1_0.md` | 冻结最终目标和 Codex 在现有权威内的自主开发权限 |
| 动态执行状态 | `PROJECT_MASTER_STATE.yaml`、`WORK_EXECUTION_STATE.json`、`harness/build-log.md` | 记录当前 Work、Source SHA、阶段、Blocker、Evidence 和下一动作 |

本 Goal 不新增 Control Plane 层、不修改六层顺序、不替换任何 Gate Validator、不另建状态机、不创建第二个 Work 入口。

## 2. 既有 Master Goal Contract 的定位

`docs/goals/YUJIAN_MASTER_GOAL_CONTRACT/` 是 2026-11-25 已经建立并进入 Main 的产品目标/历史问题/证据索引，共 12 个文件。

它继续保留并承担产品领域详细索引职责，包括：

- 13 Stage、6000ms、KF00–KF25 和视觉源素材约束；
- 六类冻结业务合同的摘要及链接；
- H01–H23 历史问题账本；
- R01–R09 根因假设登记；
- 历史 Android 设备证据；
- 量化验收指标；
- Source Provenance 和 Codex 既有执行协议。

本次新 Goal 是更高层的长期研发目标和自主执行授权，不复制、不删除、不覆盖这 12 个文件。若其摘要与 Main 上冻结合同或当前状态冲突，以对应领域原文和 Main 动态状态为准。

## 3. V1.3 必须继续作为当前活动 Work

当前活动任务保持：

`YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`

当前任务合同：

`harness/task_contracts/YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3.md`

动态状态仍由：

- `PROJECT_MASTER_STATE.yaml`
- `WORK_EXECUTION_STATE.json`
- `harness/build-log.md`

维护。

不得因为新 Goal 引入而：

- 清空或替换 V1.3 的 Task ID、阶段、状态、Source SHA 或父任务链；
- 将 V1.3 标记为完成、取消或被替代；
- 重置任何 Gate 的 retry_count/retry_budget；
- 删除历史 Evidence、失败记录或 Issue；
- 改写产品执行基线或 Control Plane Revision；
- 把 Goal 文档 Commit 冒充产品源码 Commit。

### 3.1 B010 / B011 保护

| ID | 当前已知问题 | 关闭条件 |
|---|---|---|
| B010 | 原始三份 V1.2 R1 Evidence ZIP 和 `299389.mp4` 未恢复 | 找回原文件并核验原始 SHA、来源、照片身份，完成原始 JSONL/时间线/模型/Mask/Contour/FishPath 复盘 |
| B011 | API36 AndroidTest package/readback 已修复，但三次 workflow_dispatch 均跳过物理任务；仍待有效调度 | 真实确认物理 Job 已启动并完成要求的 API36 运行与 Evidence；仅 Build/Package PASS 不得关闭 |

两项均保持 OPEN，除非最新 Main 动态状态中存在明确、可复核的关闭证据。此处记录的是 2026-12-02 采用前快照，后续状态必须以 Main 为准。

## 4. 文档采用前的 SOURCE_LOCK

本次文档准备前核验的 Main 状态：

| 项目 | 核验值 | 语义 |
|---|---|---|
| Main HEAD | `0c1172760a40c77632c32e4e9570cba44994f2b1` | 文档写入前的 Main 状态恢复提交 |
| Main 前一提交 | `2cc4d947b389647d8512148414913c1522f57c0c` | 状态恢复提交的 Parent |
| 产品执行基线 | `5e3da1cf55ad8dd329dbd52ca24955db196b9cae` | 不因 Goal 文档提交而改变 |
| Work State source_sha | `5e3da1cf55ad8dd329dbd52ca24955db196b9cae` | 必须保留原值，除非真实产品源码发生了经验证的变化 |
| Control Plane Revision | `cf14e0ee2f75676052bfbaddcbafdeb99e3e3529` | 本次文档不修改六层静态控制面 |
| V1.3 current_work exact_head | `2cc4d947b389647d8512148414913c1522f57c0c` | 动态状态中的 V1.3 Work 检查点 |
| V1.3 status | `RUNNING` | 当前活动 Work，不得替换 |

以上均为文档写入前的历史 Source Lock，不是文档提交后的实时 HEAD。任何执行必须重新 fetch 并锁定实际 Main。

## 5. 正式采用顺序：严格两次 Admission

### A. 文档提交

1. 只新增本目录两份文件。
2. 只对既有 `YUJIAN_MASTER_GOAL_CONTRACT/README.md` 做权威关系澄清和链接补充。
3. 不修改产品源码、模型资产、冻结合同、V1.3 任务合同、六层 Control Plane 或动态状态。
4. 使用普通 Fast-forward 提交到 Main。
5. 记录文档 Commit SHA 和各文件链接。
6. 校验新文档内部链接、引用路径和旧文档入口。

**该步骤结束状态只能是：** `DOCUMENTED_PENDING_ADMISSION`。不能激活 Goal。

### B. 文档后置 Admission（第一次）

在文档提交后的精确 Main HEAD 上重新执行：

```bash
git fetch origin main --prune
git checkout main
git pull --ff-only origin main
git rev-parse HEAD
git status --short
python scripts/validate_control_plane_admission.py
```

必须验证：

- 六层静态 Control Plane 全部通过；
- Project Master State 通过；
- Work Execution State 通过；
- V1.3 当前 Work、Source SHA、Control Plane Revision 和 Blocker 保留；
- 新文档路径、链接和引用有效；
- 本次文档提交没有被误识别为产品源码变更；
- 文档 Commit SHA 与本次 Admission 的 Exact-HEAD 一致。

不得复用文档提交之前的 Admission Run 或其他 SHA 的 PASS。

#### 文档路径与 Source Provenance 的特殊保护

当前 `scripts/validate_work_execution_state.py` 会比较 `WORK_EXECUTION_STATE.json.source_sha` 之后的变更路径。新 Goal 文档位于 `docs/goals/YUJIAN_GOAL_DRIVEN_AUTONOMOUS_DEVELOPMENT_V1_0/`，必须真实验证它是否被当前校验器识别为非产品源码文档。

如果 Admission 仅因该新增文档路径未列入 documentation-only allowlist 而失败：

1. 不得把 `WORK_EXECUTION_STATE.json.source_sha` 或 `PROJECT_MASTER_STATE.state_control.execution_baseline_sha` 直接改成 Goal 文档 Commit，以伪装产品源码更新。
2. 不得关闭、跳过或弱化 Work State Validator。
3. 不得删除 B010/B011 或修改 V1.3 状态来绕过校验。
4. 先确认失败确实只来自文档路径分类，再按现有 `CONTROL_PLANE_CHANGE_SYNC.md` 对现有 Validator 做**最小、精确的 documentation-only 路径兼容**；不得增加控制面层、另建 Validator 或重建状态体系。
5. 如果确需修改已注册的静态 Validator，按现有控制面变更流程更新对应 Control Plane Revision，并重新执行完整 Admission；保留产品执行基线和 Work State source_sha。
6. 若失败原因不是文档路径分类，按真实失败项处理，不得套用上述例外。

### C. Goal 激活（仅第一次 Admission PASS 后）

只有 B 阶段全部 PASS 才能激活。

1. 在现有 Main 动态状态文件中记录 Goal ID、文档路径/Commit、激活状态、第一次 Admission 的 Exact-HEAD/Run 和激活时间。
2. 优先使用现有动态状态结构；不得新建平行 `GOAL_STATUS.json` 或第二份 Work State。
3. 保持当前 V1.3 的 `task_id / current_work / phase / status / source_sha / blockers` 不变，除非有与 Goal 激活无关、且已由真实证据证明的必要状态更新。
4. B010/B011 保持原 ID、OPEN 状态和解除条件。
5. `PROJECT_MASTER_STATE.state_control.execution_baseline_sha` 与 `WORK_EXECUTION_STATE.json.source_sha` 不得因纯文档提交被伪更新为产品源码 SHA。
6. 在 `harness/build-log.md` 追加 Goal 激活记录，包含文档 Commit、首次 Admission、状态变更和保留项。

### D. 激活后最终 Admission（第二次）

完成动态状态激活提交后，再次运行：

```bash
python scripts/validate_control_plane_admission.py
```

必须在最终状态提交的精确 Main HEAD 上取得第二次 PASS，并复核：

- Goal 状态为 `GOAL_ACTIVE_AND_ADMITTED`；
- V1.3 仍是当前活动 Work；
- B010/B011 仍存在且状态准确；
- 产品执行基线、Work source_sha、Control Plane Revision 未被误改；
- 六层 Control Plane 未被重建；
- Main 历史为普通 Fast-forward，无 Force Push 或历史改写。

最终结果必须记录：

```text
GOAL_ID
GOAL_DOCUMENT_COMMIT
FIRST_POST_DOCUMENT_ADMISSION_SHA
FIRST_POST_DOCUMENT_ADMISSION_RESULT
GOAL_ACTIVATION_STATE_COMMIT
FINAL_ADMISSION_SHA
FINAL_ADMISSION_RESULT
V1_3_PRESERVED
B010_PRESERVED
B011_PRESERVED
PRODUCT_SOURCE_BASELINE_PRESERVED
CONTROL_PLANE_REVISION_PRESERVED
FINAL_STATUS=GOAL_ACTIVE_AND_ADMITTED
```

任何一步失败，都不得报告 Goal 已正式激活。

## 6. 激活后第一执行动作

Goal 激活后，不另建 V1.4 或新的并行产品 Work。

Codex 必须从 Main 最新动态状态继续当前 V1.3：

1. 重新 SOURCE_LOCK。
2. 读取当前 V1.3 合同、最新 Work State、Project Master State 和 Failure Gate。
3. 保留 B010/B011。
4. 优先处理当前可解除的真实 Gate；B010/B011 的外部依赖必须并行跟踪，但不能用其他任务通过来关闭它们。
5. 每轮完成真实功能修复、基础测试、APK/日志和 Exact-HEAD 检查后，继续下一项可执行工作。
6. 用户提供真机结果后，分析日志和 Evidence，进入下一轮根因闭环。
7. 只有达到 `00_GOAL_DRIVEN_AUTONOMOUS_DEVELOPMENT_V1_0.md` 第 4.6 节的所有最终条件，才能报告 `GOAL_ACHIEVED`。

---

## 7. 本次文档变更的明确范围

允许：

- 新增本目录 `README.md`；
- 新增本目录 `00_GOAL_DRIVEN_AUTONOMOUS_DEVELOPMENT_V1_0.md`；
- 新增本目录 `01_AUTHORITY_AND_ADOPTION_PROTOCOL.md`；
- 对既有 `docs/goals/YUJIAN_MASTER_GOAL_CONTRACT/README.md` 做最小权威关系澄清和链接补充。

禁止：

- 修改 `AGENTS.md`、`CONTROL_PLANE_REGISTRY.yaml`、六层静态控制面或 Gate Validator；
- 修改 `PROJECT_MASTER_STATE.yaml`、`WORK_EXECUTION_STATE.json` 或 build-log；
- 修改 V1.3 Task Contract、B010/B011 或历史 Evidence；
- 修改产品代码、模型、视觉资源或冻结业务合同；
- 在文档提交阶段激活 Goal。

若后置 Admission 确认存在唯一的 documentation-only 路径兼容问题，按第 5.B 节的严格例外处理；不得扩大为 Control Plane 重建。

**本次文档提交的终点是：正文完整落盘、引用有效、Main 提交成功、可执行后置 Admission。正式激活仍必须由后续采用阶段完成。**
