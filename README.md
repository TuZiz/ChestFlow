# ChestFlow

ChestFlow 是一个面向 Paper/Folia 的 Kotlin 箱子商店插件。玩家可以通过 GUI 创建出售或收购商店、调整交易数量并使用 Vault 金币结算；插件会自动生成商店牌子以及客户端悬浮商品和全息信息。

## 功能

- GUI 创建、编辑和删除箱子商店
- 出售与收购两种商店模式，按单个商品设置价格
- 交易 GUI 自由增减本次购买或出售数量
- Vault 金币结算及交易后余额提示
- 自动生成商店牌子，普通玩家可通过牌子或箱子打开交易 GUI
- 店主右键牌子进入交易 GUI，并通过右上角按钮进入编辑界面
- 店主右键商店箱子仍可正常管理箱内库存
- ProtocolLib 客户端悬浮商品、商品名称、价格与库存信息
- 玩家进服、传送、重生及客户端实体丢失后的悬浮物自动恢复
- 商店数据异步保存，默认使用本地 SQLite，并可切换 MySQL
- 支持 Folia 调度模型

## 运行要求

- Java 25
- Paper/Folia 26.1
- ProtocolLib 5.4.0 或兼容版本（必需）
- Vault 及一个 Vault 兼容经济插件（金币交易必需）
- 使用 MySQL 时需要 MySQL Server 8.0 或更高版本

SQLite JDBC 在 Java 25 上可能输出原生访问警告，可在服务端 JVM 启动参数中加入 `--enable-native-access=ALL-UNNAMED` 消除该警告。

## 安装

1. 下载或自行构建 `ChestFlow-1.0-SNAPSHOT.jar`。
2. 将 JAR 放入服务器的 `plugins` 目录。
3. 安装 ProtocolLib、Vault 和一个 Vault 兼容经济插件。
4. 启动服务器生成默认配置。

修改配置后请重启服务器。

## 使用方法

### 创建商店

1. 手持要交易的商品。
2. 潜行并右键一个尚未登记的箱子。
3. 在 GUI 中选择出售或收购模式。
4. 设置单个商品价格并确认创建。

插件会尝试在箱子相邻的空位自动放置商店牌子。

### 交易

- 普通玩家左右键商店牌子，或普通右键商店箱子，即可打开交易 GUI。
- 使用加减按钮调整本次交易数量，再点击确认交易。
- 潜行时不会打开交易 GUI。

### 管理商店

- 店主普通右键商店箱子：打开原箱子并管理库存。
- 店主右键商店牌子：打开交易 GUI，右上角会显示“编辑商店”按钮。
- 编辑 GUI 可修改交易模式、单价，或删除商店。
- GUI 删除商店只移除商店记录、牌子和悬浮展示，箱子及箱内物品会保留。
- 店主也可以潜行破坏商店牌子来删除商店。

## 配置文件

| 路径 | 用途 |
| --- | --- |
| `plugins/ChestFlow/config.yml` | 全息显示范围与刷新设置 |
| `plugins/ChestFlow/prices.yml` | 玩家可出售物品的推荐价格；未列出的物品不提供推荐价 |
| `plugins/ChestFlow/gui/main.yml` | 创建和编辑商店 GUI |
| `plugins/ChestFlow/gui/shop.yml` | 玩家交易 GUI |
| `plugins/ChestFlow/lang/zh_cn.yml` | 中文消息 |
| `plugins/ChestFlow/shops.db` | 默认 SQLite 商店数据库，由插件自动维护 |

GUI 使用 `Shape` 布局，每行必须恰好为 9 个字符。配置中的 `Schema-Version` 低于插件要求时，插件会在内存中使用 JAR 内的新布局，不会覆盖服务器上的旧文件。

## 数据库存储

默认配置使用本地 SQLite：

```yaml
storage:
  type: sqlite
  sqlite:
    file: shops.db
```

切换 MySQL 后重启服务器：

```yaml
storage:
  type: mysql
  mysql:
    host: 127.0.0.1
    port: 3306
    database: chestflow
    username: chestflow
    password: "请修改"
    use-ssl: false
    allow-public-key-retrieval: false
    timeout-millis: 5000
```

MySQL 数据库需要提前创建，插件会自动创建自己的数据表。生产环境建议启用 SSL，并使用仅拥有该数据库权限的独立账号。

所有 JDBC 操作都在插件专用 IO 线程执行，不会在 Paper/Folia 所有权线程阻塞。首次使用 SQL 存储时，如果数据库为空且存在旧版 `shops.yml`，插件会自动导入并将旧文件重命名为 `shops.yml.legacy-backup`。

自动迁移仅针对旧版 YAML。SQLite 与 MySQL 之间切换时不会自动复制已有 SQL 数据，请先自行迁移数据库。

## 命令

| 命令 | 说明 |
| --- | --- |
| `/chestflow` | 查看插件状态和使用帮助 |
| `/chestflow help` | 查看插件使用帮助 |
| `/cf` | `/chestflow` 的简写 |

## 权限

| 权限 | 默认值 | 说明 |
| --- | --- | --- |
| `chestflow.create` | 所有玩家 | 创建和编辑自己的商店 |
| `chestflow.use` | 所有玩家 | 使用商店进行交易 |
| `chestflow.remove` | 所有玩家 | 删除自己的商店 |

## 构建

```bash
mvn clean package
```

构建完成后，插件位于：

```text
target/ChestFlow-1.0-SNAPSHOT.jar
```

测试：

```bash
mvn test
```
