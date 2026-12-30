execute unless entity @s[type=minecraft:player,tag=!zaojing.read_v1,scores={zj_read_v1=72000..}] run return 0
tag @s add zaojing.read_v1
scoreboard players reset @s zj_read_v1
tellraw @s {"text":"","extra":[{"text":"【造境工坊】本地图免费分享 · 仅限非商用  #6dc05cf378","color":"gold","bold":true},{"text":"\n此 Skill 作者：渣屁屁（B站、抖音同名）","color":"white"},{"text":"\n交流群：759289447","color":"aqua"},{"text":"\n本版禁止用于网易《我的世界》中国版，含免费用途。","color":"yellow"},{"text":"\n如果您通过购买或者任何付费方式获取这张地图，那么你就被骗了！","color":"yellow"},{"text":"\n请申请退款并且保留证据，联系作者！","color":"gold"}]}
