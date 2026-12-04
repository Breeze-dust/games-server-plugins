# BlockedCombat（惊天矿工团）

> 速查卡（AI 先读这里，别先读源码）

- **一句话职责**：仿超级牛马的多房间小游戏。OP 只配一张「蓝本」（pos1/pos2 + 等待点）；玩家打开 `/bc menu` 用蓝本创建房间，拿到 4 位房间号，其他人加入。每局开始按**房间内总人数**计算实际场地大小、自动生成出生点，在一个独立虚空世界的格子里随机填满方块；场地**四周和底部是基岩、顶部是不可破坏玻璃**。默认团队 2~4 队或单人混战，每人可配置生命数，命用完转旁观，最后存活方获胜。
- **玩法来源**：籽岷 2016《惊天矿工团》+ Gitee PartyGames 的 `src/Blocked` 模块；房间/副本格子/菜单布局仿超级牛马（`SuperNiuma/`）。
- **入口 / 主流程**：`BlockedCombatPlugin#onEnable` → `BlockedCombatManager#load`（读蓝本 + 创建 `BlockedCombatRooms`）→ `/bc menu` 打开 `BlockedCombatMenu` → `BlockedCombatRooms#create`（分配副本格子 → 建临时场地 → 房主进等待室）→ 玩家加入 → 房主右键开始纸或全员准备/满员自动开局 → `BlockedCombatManager#start`（`rooms.prepare` 按人数重算尺寸/出生点 → `StartCountdown` → 分队 → 等待点 → `beginFill`）→ `beginLive`（传送进出生口袋、60 级、生存）→ 死亡/复活/淘汰 → `endGame`（排名、战绩、回大厅、`rooms.removeRoom` 释放格子）。
- **房间流程（玩家）**：
  1. 右键主城菜单的「惊天矿工团」，或 `/bc menu`；
  2. 点一张蓝本 → 选模式（单人混战 / 团队 2/3/4 队）→ 创建房间，拿到 4 位房间号；
  3. 其他人 `/bc join <房间号>` 或从菜单加入；
  4. 房主右键开始纸（或全员准备/满员自动开局）；对局开始后**不能中途加入**；
  5. 结算后所有人回主城，房间自动关闭、格子释放。
- **蓝本怎么配（OP）**：
  1. `/bc create <蓝本名>`（自动进入编辑）；
  2. 站到长方体两个对角，分别 `/bc pos1`、`/bc pos2`（同一世界；蓝本的最大尺寸就是房间尺寸上限，水平至少 8×8）；
  3. `/bc lobby` 设等待点（玩家开房后在这里等；可以放在蓝本区域内，因为蓝本本身不会被填充）；
  4. 可选 `/bc spectator` 设置观战落点（房间默认用场地上方 8 格）；
  5. `/bc mode team|ffa`、`/bc teams 2-4` 设默认模式/队数；`/bc save`。
  - **蓝本只提供尺寸和等待点，不复制方块**；房间里的方块是每局随机生成的。
- **命令**：`/bc`（别名 `kbg`）——
  - 玩家：`menu`、`join <房间号>`、`leave`、`list`、`stats [玩家]`、`help`；
  - 房间：`room create <蓝本> [ffa|team2|team3|team4]`、`room join <房间号>`、`room leave`、`room start [房间号]`、`room stop [房间号]`、`room list`、`room info [房间号]`；`start/stop` 也可直接用；
  - 管理（`isOp()` 或 `bc.admin`）：蓝本 `create/edit/remove/rename`、`pos1/pos2/lobby/spectator/mode/teams/save`、`reload`、`stats reset`、`room stop`。
- **配置**：`server/plugins/BlockedCombat/config.yml`（模板 `BlockedCombat/src/main/resources/config.yml`）——
  - 全局：`min-players`（默认 2）、`max-players`（默认 8）、`lives`（默认 3）、`game-seconds`（默认 600，0 = 无时限）、`respawn-protection-seconds`、`fill-blocks-per-tick`、`max-volume`（蓝本体积上限）、`max-barrels`、`safe-radius`、`region-margin`、`blocks`（Material: 权重）、`safe-blocks`、`barrel-loot`、`countdown.*`。
  - 房间（`rooms` 段）：
    - `world`（默认 `world_bc_rooms`，不存在会自动建虚空世界；必须和蓝本世界不同）
    - `gap`（房间格子间隔，默认 64）、`columns`（每行几个，默认 3）、`max-rooms`（默认 8）
    - `base-size`（2 人时边长，默认 24）、`per-player`（每多 1 人加多少，默认 4）、`max-size`（边长上限，默认 64）
    - `height`（0 = 蓝本高度）、`y`（0 = 蓝本 minY）、`spawn-y-percent`（出生高度比例，默认 0.5 = 场地中心高度）、`spawn-inset`（出生点离边缘的最小格数，默认 5）
  - **尺寸公式**：`target = base-size + per-player × (人数 - 2)`，封顶 `max-size` 和蓝本较长边；实际 X/Z 按蓝本长宽比例缩放，居中放进房间格子。
  - **出生点**：团队模式生成「队伍数」个（`max(2, min(teams, 人数))`）；单人混战生成「人数」个。全部在场地**内圈**（离边缘至少 `spawn-inset` 格）环形分布，高度默认在场地中心（`spawn-y-percent: 0.5`），不需要 OP 摆。
  - 关服时 `shutdown()` 只把蓝本写回 `config.yml`，**房间临时场地不写盘**；运行中手改线上 `config.yml` 仍会被关服时的内存值覆盖，按工程约定先停服再覆盖。
- **每局规则**：
  - 房间格子里：实际场地外全部是**基岩**；场地底部和四壁是**基岩**；顶上是 **GLASS**，且只在这一层不可破坏（`BlockedCombatListener#isSealed`）。想换顶部材质/形状改 `BlockedCombatManager#pickBlock`。
  - 出生点周围 `safe-radius` 格内只放木头/石头/煤等能徒手挖开的方块；木桶按 `barrel-loot` 装战利品，每局最多 `max-barrels` 个；TNT 权重 0.3。
  - 开局空手、生存模式、60 级、背包清空；等待室是冒险模式。
  - 团队模式友伤关闭（近战/弹射物都取消）；对局中 PvP、摔落伤害开启；等待室不掉血不掉饥饿。
  - 死亡扣 1 命，原版掉落留在原地；还有命在队伍出生点复活（带抗性），没命转旁观并传送到场地上方。
  - 水平离开场地 `region-margin` 格、或垂直离开场地（包括站到玻璃顶上）直接判死。
  - 只剩 1 支有存活玩家的队伍/玩家 → 立即结算；时间到按「剩余生命 → 存活人数 → 击杀数」排名，同分并列。
- **常改文件**：

  | 需求 | 文件 |
  | --- | --- |
  | 房间登记、副本格子、按人数算尺寸/出生点 | `BlockedCombat/src/main/java/com/blockedcombat/BlockedCombatRooms.java` |
  | 房间数据结构 | `BlockedCombat/src/main/java/com/blockedcombat/BlockedCombatRoom.java`、`RoomZone.java` |
  | 开局/填图/封闭外壳/分队/计时/死亡复活/结算/战绩 | `BlockedCombat/src/main/java/com/blockedcombat/BlockedCombatManager.java` |
  | 房间菜单与点击 | `BlockedCombat/src/main/java/com/blockedcombat/BlockedCombatMenu.java`、`BlockedCombatMenuListener.java` |
  | 方块保护（基岩/顶层玻璃）、友伤、越界、传送门 | `BlockedCombat/src/main/java/com/blockedcombat/BlockedCombatListener.java` |
  | `/bc` 命令、帮助与补全 | `BlockedCombat/src/main/java/com/blockedcombat/BlockedCombatCommand.java` |
  | 蓝本字段 | `BlockedCombat/src/main/java/com/blockedcombat/BlockedCombatArena.java` |
  | 显示名 / 图标 / 颜色 | `BlockedCombat/src/main/resources/plugin.yml` |
  | 默认配置 | `BlockedCombat/src/main/resources/config.yml` |
- **常见坑**：
  - **蓝本世界和 `rooms.world` 不能相同**：不同房间共用副本世界，蓝本世界只用来配尺寸/等待点。
  - **蓝本水平尺寸至少 8×8**，否则无法开房；房间格子按蓝本最大尺寸预留，选大蓝本会占更多空间。
  - **房间对局中不能中途加入**：菜单里显示「对局已开始」，这是刻意限制（避免破坏已经分好的队伍/生命）。
  - **改蓝本尺寸不影响已开的房间**：房间创建时会锁定蓝本水平尺寸；需要新尺寸就新开房间。删除/改名蓝本时如果有房间在用会被拒绝。
  - **非 OP 挖不动**：房间在独立虚空世界，不受主世界 `spawn-protection` 影响；如果蓝本放在主世界出生点附近只影响蓝本本身，房间不受影响。GTB 的全局方块保护在 HIGHEST 被本插件对「场内 + 对局中 + 参赛者」显式放行。
  - **顶部玻璃不可破坏**：`BlockedCombatListener#isSealed` 同时拦截了顶层 GLASS 的破坏和爆炸；四周/底部基岩天然不可破坏。
  - **房间格子不主动清空**：房间结束只释放格子，下次开房填图会覆盖整格；服务器崩溃/重启后残留方块也会在复用格子时被覆盖，不需要手动清理。
  - **没有 `/bc build` / `/bc spawn`**：尺寸和出生点全部自动生成；旧版本的手工 spawn/build 命令已移除。
  - **没装 HubCore 也能跑**：HubAPI 调用是空操作，但 `/bc` 命令和房间规则不受影响。
- **验证方法**（新服第一次上线）：
  1. 停服 → 上传 `BlockedCombat.jar` + `HubCore/config.yml` → 启动；控制台应出现「惊天矿工团（BlockedCombat）已启用。」和「已载入 N 张蓝本。」。
  2. `/bc create test` → 两个对角 `/bc pos1`、`/bc pos2`（例如 46×15×46）→ `/bc lobby` → `/bc save`。
  3. `/bc menu`：能看到蓝本 test；点创建 → 选团队 4 队 → 创建 → 拿到房间号，被传到等待点，快捷栏有准备染料/退出床/开始纸。
  4. 第二名玩家 `/bc join <房间号>` → 4 队模式人数少会自动变成 2 队；全员准备或房主开始。
  5. 倒计时后：每队被传进各自的出生口袋；场内应是「基岩外壳 + 顶部玻璃 + 内部随机方块」；挖方块有掉落，同队互打被取消，死亡扣命复活，命用完转旁观。
  6. 只剩一队 → 结算并回主城；`/bc list` 房间消失；`/bc stats <玩家>` 胜场/击杀/死亡/局数增加。
  7. 8 人单人混战再开一局：应生成 8 个出生点，场地边长比 2 人局明显更大；想调公式改 `rooms.base-size / per-player / max-size`。
  8. 重进服务器：蓝本还在；房间不持久（重启后全部关闭），副本世界里的残留方块会在下次开房时被覆盖。
- **未确认 / TODO**：
  - 本轮只做编译 + `verify.ps1`，**没有真机启动测试**（本地服务器正在运行，未重启）；首次上线请按上面 8 步走一遍。
  - HubCore 菜单入口已写进 `新服务器小游戏插件/HubCore/config.yml` 的 `games`（`bc menu`）和 `menu.items['26']`（`cmd:bc menu`），停服上传后生效。
  - 房间不持久、不支持中途加入/断线重连回房；需要的话后续按 SuperNiuma 的 `awayParticipants` 方式补。
  - 大蓝本（接近 `max-volume`）的首次开房/填图耗时未实测；默认 4096 格/tick。
