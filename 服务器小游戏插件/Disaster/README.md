# Disaster（末日降临）

> 速查卡（AI 先读这里，别先读源码）

- **一句话职责**：多场地的灾难生存小游戏。玩家进入场地等待室，开局后灾难按间隔随机降临，活到最后的人获胜；整场结束按快照把场地还原，结算写进 `players.yml` 的 `games.disaster`。
- **入口 / 主流程**：`DisasterPlugin#onEnable` → `DisasterManager#load`（读 `arenas`、载入各场快照）→ `/disaster join <场地>` 或主城菜单「末日降临」→ `DisasterManager#join`（清背包、发准备/退出床/投票/开始纸）→ `WaitCountdown` 自动倒计时或 OP 右键开始纸 → `DisasterManager#start`（`StartCountdown` 3 秒）→ `beginLive`（应用投票修正、清点存活、启动每秒 `liveTask`）→ `DisasterScheduler#tick`（每秒脉冲活动灾难、按间隔抽新灾难）→ 只剩 1 人或时间到 → `endGame`（排名、统计、`ArcadeBridge.report`、回大厅）→ `SnapshotService#startRestore` 分批还原 → `WAITING`。
- **灾难**：24 个常驻（TNT 雨、铁砧雨、箭雨、火球雨、流星雨、雷暴、酸雨、洪水上涨、岩浆上涨、地板变岩浆、消失方块、塌陷、龙卷风、暴风雪、热浪、缩圈、地雷、蜘蛛网、地震、僵尸潮、凋灵、掠夺者入侵、爆炸羊、零重力）+ 5 个派对类（镜像操作、西蒙说、红绿灯、大小变化、核弹；只在 `party-mode: true` 的场地进入抽取池）。
- **附加系统**：
  - **局内掉落**：`loot.*`，每 N 秒在随机存活玩家附近空投，权重表 `MATERIAL:数量:权重`。
  - **开局投票**：`voting.*`，倒计时期间右键「规则投票」或自动打开；超过阈值（默认过半）且最多 2 条生效（一心 / 开 PvP / 随机交换）。
  - **专属死亡播报**：`death-messages.<灾难id>`，缺失时回落到 `pvp` / `generic`；原版死亡消息被屏蔽。
- **命令**：`/disaster`（别名 `dm`、`doom`）
  - 玩家：`help`、`list`、`join <场地>`、`leave`、`stats [玩家]`
  - 管理（`disaster.admin` / OP）：`create <名字>`、`pos1|pos2|lobby|spectator <场地>`、`spawn add|clear|auto <场地> [数量]`、`save <场地>`、`start|stop [场地]`、`display <场地> <名字>`、`remove <名字> confirm`、`reload`、`stats reset <玩家>`
- **配置**：`server/plugins/Disaster/config.yml`（模板 `src/main/resources/config.yml`）
  - 全局：`min-players`、`max-players`、`game-seconds`、`first-disaster-delay-seconds`、`disaster-interval-seconds`、`disaster-interval-jitter-seconds`、`max-simultaneous`、`max-duration-seconds`、`blocks-per-pulse`、`entities-per-disaster`、`party-mode`、`region-margin`
  - 每场覆盖：`arenas.<名>.min-players` 等同名键；`arenas.<名>.enabled-disasters` 列表可只开指定灾难；`arenas.<名>.disasters.<id>.*` 可覆盖权重/时长/次数
  - 还原预算：`restore.blocks-per-tick`（默认 8192）
  - 画刷：`disasters.<id>.enabled|weight|duration-seconds|max-triggers`
- **场地文件**：`arenas.<名>` 由插件写回；`plugin save <场地>` 生成 `plugins/Disaster/arena-<名>.snap`（只存非空气方块，`x,y,z;blockdata` 每行一条）。
- **常改文件**

  | 想改什么 | 改哪里 |
  | --- | --- |
  | 灾难参数/权重/开关 | `config.yml` 的 `disasters` 段 |
  | 死亡文案 | `config.yml` 的 `death-messages` |
  | 掉落表 | `config.yml` 的 `loot.items` |
  | 投票项 | `config.yml` 的 `voting.options` + `ModifierRegistry` |
  | 新增灾难 | `disaster/impl/XxxDisaster.java` + `DisasterRegistry` 注册 |
  | 场地几何 | `/disaster pos1/pos2/lobby/spectator/spawn`，不要手改 yml |
  | 开局/结算 | `DisasterManager#start` / `#beginLive` / `#endGame` |
  | 场地还原 | `snapshot/SnapshotService` + `ArenaSnapshot` |

- **常见坑**
  - `HIGHEST` 监听器必须先 `arenaAt(location) == null → return`，否则会吃掉别的小游戏的事件（AGENTS.md §5.5）。
  - 关服会回写 `arenas`：`saveAll()` 先 `reloadConfig()` 再只重写 `arenas`，不要改成整份覆盖。
  - 抓快照必须在干净地图上、且场地处于 `WAITING`；对局中 `save` 会被拒绝。
  - 流体/火焰只允许场内流动：`BlockFromToEvent` / `BlockIgniteEvent` / `BlockBurnEvent` 已拦截跨场。
  - 缩圈**不用**全局 `WorldBorder`，只做场内安全半径 + 圈外扣血。
  - 非街机派对池游戏：每个 `WaitCountdown` 都 `.exemptFromGlobalSuppression()`，退出床不要判全局抑制。
  - 凋灵/末影人改方块已在 `EntityChangeBlockEvent` 里拦掉，避免拆地图。
- **验证方法**
  1. `.\build.ps1 -Only Disaster -Deploy` → `.build\out\Disaster.jar`
  2. `.\verify.ps1` → `all good (0 problems)`
  3. 进服：`/disaster create test` → 站到对角 `/disaster pos1 test` `/disaster pos2 test` → `/disaster lobby test` → `/disaster spawn auto test 8` → `/disaster save test`（应显示快照方块数）
  4. 两人 `/disaster join test` → 准备/开始纸 → 观察倒计时、首个灾难、死亡播报、旁观、最后一人获胜
  5. 结算后确认场地完全还原、无残留 TNT/怪物/掉落物
- **未确认 / TODO**
  - 尚未真机启动测试（编译与静态检查已过）。
  - 派对灾难的操作钩子（镜像/红绿灯/西蒙说）在真实客户端上的手感需要实测调参。
  - 大场地快照抓取/还原耗时需要按实际地图调整 `restore.blocks-per-tick`。
