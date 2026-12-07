# Disaster（末日降临）

> 速查卡（AI 先读这里，别先读源码）

- **一句话职责**：灾难生存小游戏，两种开法——①**模板 + 房间**：OP 搭一张模板图，玩家 `/disaster create <模板>` 自动把它复制到副本世界的独立槽位并开房；`/disaster join [房间号]` 加入。②**固定场地**：直接 `/disaster join <场地>`，结算后按快照还原。玩家撑过轮番降临的灾难，活到最后者获胜。
- **入口 / 主流程（房间模式）**：`/disaster create <模板>` → `RoomManager#create`（分配槽位 → 生成平移后的 `DisasterArena` → `RoomCopyJob` 按 tick 复制地图）→ 复制完成 `onRoomReady` 把房主送进等待室 → 其他人 `/disaster join <房间号>` → 正常对局 → `endGame` 发现是 ephemeral 场地：直接释放房间、清空槽位，不走快照。
- **入口 / 主流程（固定场地）**：`DisasterPlugin#onEnable` → `DisasterManager#load`（读 `arenas`、载入各场快照）→ `/disaster join <场地>` 或主城菜单「末日降临」→ 等待室 → `start` → `beginLive` → 每秒 `liveTask` → `endGame` → `SnapshotService#startRestore` 分批还原。
- **灾难**：24 个常驻（TNT 雨、铁砧雨、箭雨、火球雨、流星雨、雷暴、酸雨、洪水上涨、岩浆上涨、地板变岩浆、消失方块、塌陷、龙卷风、暴风雪、热浪、缩圈、地雷、蜘蛛网、地震、僵尸潮、凋灵、掠夺者入侵、爆炸羊、零重力）+ 5 个派对类（镜像操作、西蒙说、红绿灯、大小变化、核弹；只在 `party-mode: true` 的场地进入抽取池）。
- **附加系统**：
  - **局内掉落**：`loot.*`，每 N 秒在随机存活玩家附近空投，权重表 `MATERIAL:数量:权重`。
  - **开局投票**：`voting.*`，倒计时期间右键「规则投票」或自动打开；超过阈值（默认过半）且最多 2 条生效（一心 / 开 PvP / 随机交换）。
  - **专属死亡播报**：`death-messages.<灾难id>`，缺失时回落到 `pvp` / `generic`；原版死亡消息被屏蔽。
- **命令**：`/disaster`（别名 `dm`、`doom`）
  - 玩家：`help`、`list`、`create <模板>`（创建房间）、`join [房间号]`（不填 = 进人最多的等待房间）、`leave`、`stats [玩家]`、`room list`、`room stop <房间号>`
  - 兼容别名：`room create <模板>`、`room join <房间号>`
  - 管理（`disaster.admin` / OP）：`new <名字>`（新建场地配置）、`template <场地> <true|false>`、`pos1|pos2|lobby|spectator <场地>`、`spawn add|clear|auto <场地> [数量]`、`save <场地>`（固定场地快照）、`start|stop [场地]`（管理员可单人开局）、`display <场地> <名字>`、`remove <名字> confirm`、`reload`、`stats reset <玩家>`
- **两种模式怎么选**
  - **房间模式**：`/disaster new 大厅图` → 配好 pos1/pos2/lobby/出生点 → `/disaster template 大厅图 true`。模板的 **lobby、观战点、所有出生点都必须落在 pos1/pos2 范围内**（会被一起复制），否则开房会被拒绝。副本世界 `rooms.world` 自动创建，每个房间占一个网格槽位；结算后槽位分批清空再释放。
  - **固定场地**：不加 template 标记，直接 join；适合只有一张图、不需要多开的场合。
- **配置**：`plugins/Disaster/config.yml`（全局规则，模板 `src/main/resources/config.yml`）、
  `plugins/Disaster/disasters.yml`（灾难参数 + 死亡文案）、`plugins/Disaster/arenas.yml`（场地，插件自动写回；旧版会自动从 config.yml 迁移）
  - 全局：`min-players`、`max-players`、`game-seconds`、`first-disaster-delay-seconds`、`disaster-interval-seconds`、`disaster-interval-jitter-seconds`、`max-simultaneous`、`max-duration-seconds`、`blocks-per-pulse`、`entities-per-disaster`、`party-mode`、`region-margin`
  - 每场覆盖：`arenas.<名>.min-players` 等同名键；`arenas.<名>.enabled-disasters` 列表可只开指定灾难；`arenas.<名>.disasters.<id>.*` 可覆盖权重/时长/次数
  - 还原预算：`restore.blocks-per-tick`（默认 8192）
  - 房间：`rooms.world`（默认 `world_disaster_rooms`）、`rooms.gap`、`rooms.columns`、`rooms.max-rooms`、`rooms.max-volume`、`rooms.copy-blocks-per-tick`、`rooms.clear-blocks-per-tick`
  - 画刷：`disasters.<id>.enabled|weight|duration-seconds|max-triggers`
- **场地文件**：`arenas.yml` 由插件写回；`/disaster save <场地>` 生成 `plugins/Disaster/arena-<名>.snap`（只存非空气方块，`x,y,z;blockdata` 每行一条）。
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
  - 抓快照必须在干净地图上、且场地处于 `WAITING`；对局中 `save` 会被拒绝。房间模式不需要快照，模板请保持干净。
  - 模板的 lobby/观战点/出生点必须在 pos1/pos2 内；副本世界 `rooms.world` 不能和模板世界相同。
  - `pos1/pos2` 记录的是**脚所在的那一格**（含端点），不是脚踩着的方块；要把地板圈进区域，请把 pos1 设在地板那一层。
  - 流体/火焰只允许场内流动：`BlockFromToEvent` / `BlockIgniteEvent` / `BlockBurnEvent` 已拦截跨场。
  - 缩圈**不用**全局 `WorldBorder`，只做场内安全半径 + 圈外扣血。
  - 非街机派对池游戏：每个 `WaitCountdown` 都 `.exemptFromGlobalSuppression()`，退出床不要判全局抑制。
  - 凋灵/末影人改方块已在 `EntityChangeBlockEvent` 里拦掉，避免拆地图。
- **验证方法**
  1. `.\build.ps1 -Only Disaster -Deploy` → `.build\out\Disaster.jar`
  2. `.\verify.ps1` → `all good (0 problems)`
  3. 房间模式：`/disaster new test` → 配好点位 → `/disaster template test true` → `/disaster create test`（应提示「正在复制地图」并返回房间号）→ `/disaster join <房间号>` → 开局
  4. 固定场地：`/disaster save test`（应显示快照方块数）→ 两人 join → 开局
  5. 观察倒计时、首个灾难、死亡播报、旁观、最后一人获胜
  6. 结算后：房间模式应自动释放房间、`/disaster room list` 里消失；固定场地应完全还原、无残留 TNT/怪物/掉落物
- **未确认 / TODO**
  - 尚未真机启动测试（编译与静态检查已过）。
  - 派对灾难的操作钩子（镜像/红绿灯/西蒙说）在真实客户端上的手感需要实测调参。
  - 大场地快照抓取/还原耗时需要按实际地图调整 `restore.blocks-per-tick`。
