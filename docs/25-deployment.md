# 部署 PixRoom

PixRoom 可以构建为单个 Spring Boot JAR，提供 Vue 网页、API 和静态资源。构建机需要 Java 17+、Maven 3.9+、Node 22.18+ 或 24.12+ 和 Python 3。运行机需要 Java 17+ 和可访问的 MySQL 8。

## 构建

在仓库根目录执行：

~~~powershell
./build.ps1
~~~

构建产物为 `backend/target/pixroom.jar`。脚本运行前后端测试并检查打包资源。

## 配置并启动

创建使用 utf8mb4 的 MySQL 数据库，给应用账号授予该库的读写与迁移权限。使用环境变量设置运行参数：

| 变量 | 用途 |
| --- | --- |
| `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` | MySQL JDBC 地址与应用账号 |
| `JWT_SECRET` | 至少 32 字节的随机值，用于会话签名 |
| `APP_DATA_SECRET` | 可选，用于加密用户配置的模型 Key，缺省时使用 `JWT_SECRET` |
| `APP_ORIGIN` | 访问站点的网页源，例如 https://pixroom.example.com |
| `STORAGE_ROOT` | 上传文件的持久化目录，默认为 ./data/uploads |
| `AI_ENABLED`、`AI_API_KEY`、`AI_BASE_URL`、`AI_MODEL` | 可选的共享模型配置 |
| `MAIL_USERNAME`、`MAIL_PASSWORD`、`ACCOUNT_RECOVERY_BASE_URL` | 可选的邮件找回配置 |

将 JAR 放入独立运行目录，然后启动：

~~~powershell
java -jar pixroom.jar --spring.profiles.active=prod --server.port=8080
~~~

首次启动时 Flyway 会建立数据库结构并导入种子数据。种子管理员与演示账号适用于本机开发或受控演示。将站点开放给外部访问前，先修改或禁用默认账号并配置 HTTPS。

## 验收与备份

用浏览器检查登录、保存房间、拍照上传、社区浏览与宠物互动。启用邮件后，用独立账号验证绑定邮箱与密码重置。通过重启检查房间和媒体是否仍可访问。

备份 MySQL 数据库、`STORAGE_ROOT` 下的文件和应用密钥配置。恢复时保留原 `APP_DATA_SECRET` 或 `JWT_SECRET`，否则已加密的用户模型 Key 需要重新填写。
