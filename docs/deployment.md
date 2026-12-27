# 纸间商店部署指南

发布包包含可执行文件 `shop.jar`、建表脚本 `schema.sql` 和本指南。运行环境需要 Java 21 或兼容的较新版本，以及 MySQL 8.4。应用使用模拟支付，发货通知通过 SMTP 发送。

## 1. 校验并解压

将压缩包和同名的 `.sha256` 文件放入同一目录。下列命令以 0.1.0 版为例。Linux 可用 `sha256sum -c` 代替 `shasum -a 256 -c`。

```sh
shasum -a 256 -c paper-campus-shop-0.1.0.tar.gz.sha256 &&
tar -xzf paper-campus-shop-0.1.0.tar.gz
cd paper-campus-shop-0.1.0
java -version
```

## 2. 准备数据库

以下示例假定应用与数据库在同一台主机上。由数据库维护者在解压目录打开 MySQL 客户端，使用有建库权限的账号执行下列命令。先将密码占位符替换为独立生成的强密码。

```sql
CREATE DATABASE paper_campus_shop CHARACTER SET utf8mb4;
USE paper_campus_shop;
SOURCE schema.sql;
CREATE USER 'paper_shop'@'localhost' IDENTIFIED BY '<替换为应用数据库密码>';
GRANT SELECT, INSERT, UPDATE, DELETE ON paper_campus_shop.* TO 'paper_shop'@'localhost';
```

此方式由维护者预先建表，应用启动时需设置 `SPRING_SQL_INIT_MODE=never`。已有数据库应先备份并核对表结构，升级时无需重复建库或创建账号。

## 3. 启动服务

在服务运行环境中设置 `SHOP_DB_PASSWORD`，值与上一步创建的应用账号密码一致。使用独立的普通系统账号运行，保持凭据与发布包分离。以下示例仅监听本机。

```sh
export SHOP_DB_URL='jdbc:mysql://127.0.0.1:3306/paper_campus_shop'
export SHOP_DB_USER='paper_shop'
export SPRING_SQL_INIT_MODE=never
export SERVER_ADDRESS=127.0.0.1
export SERVER_PORT=8080
java -jar shop.jar
```

在本机访问 <http://127.0.0.1:8080/>。初始商品目录为空。对外提供服务时，在同机 HTTPS 反向代理后运行应用，设置 `SERVER_SERVLET_SESSION_COOKIE_SECURE=true`，并通过服务管理器维护启动命令和环境变量。若采用独立托管的数据库，按实际连接地址、授权来源和服务商的加密要求调整数据库配置。

## 4. 配置发货通知

在启动前设置邮件环境变量，变更配置后重启应用。

| 变量 | 用途 |
| --- | --- |
| `SPRING_MAIL_HOST` | SMTP 服务器地址 |
| `SPRING_MAIL_PORT` | 默认 587，使用 STARTTLS |
| `SPRING_MAIL_USERNAME` | SMTP 登录账号 |
| `SPRING_MAIL_PASSWORD` | 邮件服务商提供的密码或授权码 |
| `SHOP_MAIL_FROM` | 发件邮箱，默认使用 SMTP 登录账号 |

使用 465 端口的隐式 TLS 时，设置 `SPRING_MAIL_PORT=465`、`SHOP_MAIL_SSL=true` 和 `SHOP_MAIL_STARTTLS=false`。未配置发件服务时，确认发货仍然生效。配置完成后可在后台订单详情重试发送。

## 5. 开通管理员并验收

1. 在 `/register` 注册管理员账号。由数据库维护者核对账号归属，将下方示例邮箱换成实际邮箱，执行授权语句。

   ```sql
   USE paper_campus_shop;
   INSERT INTO shop_admins (customer_id)
   SELECT id FROM customers WHERE email = 'manager@example.org';
   ```

2. 确认新增一条授权记录。重新登录，进入 `/admin`，添加一件单价 8.90 元、库存 3 件的在售商品。
3. 用另一个浏览器会话注册顾客，搜索商品并购买 2 件。先模拟付款失败，再重试成功。核对订单总额为 17.80 元，剩余库存 1 件。
4. 管理员确认发货。核对顾客订单历史、销售报表，以及收件箱中的订单号和金额。若使用本地收件箱，公网发信能力仍需在上线后单独验证。
5. 重启服务并重新登录，确认订单、库存和销售额保持不变。上线后再通过实际站点地址检查 HTTPS、登录、下单和邮件送达。
