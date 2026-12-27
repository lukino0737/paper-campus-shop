# 纸间 · 校园文创商店

**《网络应用架构设计与开发》课程实验 · 题目 A**

姓名　陈文涵　　学号　202430450280

[访问线上商店](https://paper-campus-shop.eastasia.cloudapp.azure.com/) · [功能验收步骤](docs/acceptance.md) · [部署指南](docs/deployment.md)

顾客可以按名称查找校园文创商品、加入购物车、模拟付款并查询订单。管理员可以维护目录、处理发货、重试邮件和查看销售报表。网站使用模拟支付，不会发生真实扣款。体验时请填写虚构的收货信息。

![顾客注册页面实测截图](docs/registration.png)

## 本地运行

准备 JDK 21 或兼容的较新 JDK，并启动 MySQL 8.4。在 MySQL 中创建数据库，给应用账号授予该数据库的建表、查询和写入权限。

```sql
CREATE DATABASE paper_campus_shop CHARACTER SET utf8mb4;
```

配置环境变量后，在项目目录执行以下命令。将账号和密码示例替换成本地值。

```sh
export SHOP_DB_URL='jdbc:mysql://localhost:3306/paper_campus_shop'
export SHOP_DB_USER='你的数据库账号'
export SHOP_DB_PASSWORD='你的数据库密码'
./mvnw spring-boot:run
```

打开 <http://localhost:8080/> 浏览商品，或访问 <http://localhost:8080/register> 注册账号。首次启动会自动创建业务表，应用账号需具备建表及外键引用权限。在 Windows 上可使用 mvnw.cmd。

## 发布打包

在 macOS 或 Linux 上运行 `./scripts/package-release.sh`，脚本会清理构建目录、执行测试、生成可执行 JAR，并在 `target/` 下输出版本化的 `.tar.gz` 压缩包及 SHA-256 校验文件。部署机只需准备 Java 运行环境和 MySQL，无需安装 Maven。

发布包包含应用、建表脚本和[部署指南](docs/deployment.md)。数据库密码和邮件凭据通过运行环境提供。在 Ubuntu 上使用 Nginx 和 Certbot 时，参见[单机 HTTPS 部署](deploy/README.md)。

## 管理员访问

管理员和顾客共用登录页。新注册的账号默认为普通顾客。由数据库维护者核对已注册的账号归属后，在商店数据库中执行以下语句，将示例邮箱替换为实际邮箱。

```sql
INSERT INTO shop_admins (customer_id)
SELECT id FROM customers WHERE email = 'manager@example.org';
```

首次授权应插入一行。管理员重新登录后，在「我的账号」点击「进入管理后台」，或直接访问 `/admin`。授权在登录时读取。删除对应授权记录后，该账号下次登录将恢复为普通顾客，已经登录的会话在退出或到期前仍保留原权限。

## 商品目录

商店首页向访客和已登录用户展示在售商品的名称、价格和库存。输入部分商品名称即可搜索，清除关键词可返回完整目录。库存为零的在售商品标记为「暂时缺货」。

在管理后台选择「商品目录管理」可以新增商品、修改名称、价格与库存。编辑时取消勾选「上架销售」即可下架，再次勾选可恢复在售。确认删除后商品从目录移除，数据库保留商品编号和记录，供历史单据引用。

## 购物车

登录后可以从商品页加购，在购物车中修改数量、移除商品并查看合计。购物车按账号保存，重新登录后仍可查看。单价和可购数量以当前商品目录为准。已下架或库存不足的条目会提示原因，并从可购合计中排除。

## 结算与订单

从购物车选择「去结算」，核对可购商品和金额，填写收货人、联系电话与地址后提交。创建的订单处于待付款状态，保留下单时的商品名称、单价与数量。已下单的商品移出购物车，其余条目保留。库存于付款阶段扣减。

登录后从「我的账号」进入「我的订单」，按下单时间从新到旧查看历史记录。点击「查看详情」可核对收货信息和下单时的商品明细，待付款订单可选择「继续付款」。

## 模拟支付

在待付款订单详情页选择「模拟支付成功」或「模拟支付失败」。成功时按订单数量扣减库存，记录付款时间，订单转为待发货。失败后可以在原订单重试。任一商品已下架或库存不足时，整笔订单继续待付款，所有商品的库存均保持原值。

## 订单管理

管理员从「管理后台」进入「订单管理」，按待付款、待发货或已发货筛选订单。打开待发货订单核对商品与收货信息后，点击「确认发货」。顾客可在「我的订单」查看最新状态，在详情页查看发货时间。

## 发货确认邮件

确认发货后，系统向顾客的注册邮箱发送订单编号、发货时间、商品明细和实付金额。邮件使用下单时的商品名称与单价，不包含收货地址和联系电话。

在应用启动前配置以下环境变量。请通过运行环境提供 SMTP 凭据，避免将密码或授权码写入仓库。

| 环境变量 | 说明 |
| --- | --- |
| `SPRING_MAIL_HOST` | SMTP 服务器地址 |
| `SPRING_MAIL_PORT` | 默认使用 587 端口并要求 STARTTLS |
| `SPRING_MAIL_USERNAME` | SMTP 登录账号 |
| `SPRING_MAIL_PASSWORD` | 邮件服务商提供的密码或授权码 |
| `SHOP_MAIL_FROM` | 发件邮箱，默认使用 SMTP 登录账号 |

若服务商要求使用 465 端口的隐式 TLS，请同时设置 `SPRING_MAIL_PORT=465`、`SHOP_MAIL_SSL=true` 和 `SHOP_MAIL_STARTTLS=false`。

管理员可在订单详情查看发送结果。「邮件服务器已接收」表示 SMTP 服务器已接受邮件。未配置邮箱或发送失败时，订单仍保持已发货，修复配置并重启应用后可点击「重试发送邮件」。发送超过 5 分钟仍无结果时，请先核对邮件服务商的发送记录，再决定是否重试，以免重复投递。

## 销售统计报表

在「管理后台」进入「销售统计报表」，可查看销售额、付款订单数、售出件数和平均每单金额。默认统计全部已付款订单。按付款日期筛选时包含起止两天，也可以只填开始或结束日期。

「每日销售」按付款日期从新到旧列出有成交的日期。「商品销售排行」按商品编号合并销量，按销售额从高到低排列。同一商品在统计期内改名时，显示该期间最近一笔成交记录中的名称。金额按每笔订单的成交价计算，商品后续改价或下架不影响历史数据。

## 验证

运行 `./mvnw test` 执行集成测试。测试使用独立的 H2 内存数据库和测试收件箱，无需连接外部邮件服务。运行 `./mvnw package` 测试并打包。

## 文件说明

Java 源文件位于 [src/main/java/cn/zhijian/shop](src/main/java/cn/zhijian/shop)。下表中的 Java 路径相对于该目录。

| 路径 | 用途 |
| --- | --- |
| ShopApplication.java | Spring Boot 应用入口 |
| ShopSecurity.java | 登录认证、后台权限与密码编码 |
| customer/RegistrationController.java、customer/AccountController.java | 注册校验、登录页和个人账号页 |
| customer/StorefrontController.java | 在售商品展示与名称检索 |
| customer/CartController.java、customer/CartService.java | 购物车增删、数量更新及库存检查 |
| customer/CheckoutController.java、customer/Shipping.java | 收货信息校验、结算、付款入口和订单历史 |
| customer/CheckoutService.java | 提交订单、保存成交明细、模拟付款和库存扣减 |
| order/OrderQueries.java | 查询订单和明细，按顾客身份限制访问，付款时锁定订单 |
| admin/AdminController.java、admin/ProductController.java | 后台入口、商品增删改和上下架 |
| admin/AdminOrderController.java、admin/AdminOrderService.java | 按状态查询订单、确认发货、记录邮件任务 |
| admin/ShipmentEmailService.java | 发送发货确认邮件和处理重试 |
| admin/SalesReportController.java、admin/SalesReportService.java | 校验日期范围，按付款日期和商品统计销售数据 |

| 仓库路径 | 用途 |
| --- | --- |
| [src/main/resources/schema.sql](src/main/resources/schema.sql) | 九张业务表及其主键、外键和唯一约束 |
| [src/main/resources/application.properties](src/main/resources/application.properties) | 数据源、初始化和邮件配置 |
| [src/main/resources/templates](src/main/resources/templates) | 顾客与管理后台的 Thymeleaf 模板 |
| [src/main/resources/static/css/shop.css](src/main/resources/static/css/shop.css) | 桌面与移动端页面样式 |
| [src/test/java/cn/zhijian/shop](src/test/java/cn/zhijian/shop) | 顾客、管理员、交易流程和报表的集成测试 |
| [scripts/package-release.sh](scripts/package-release.sh) | 构建、测试、发布包与校验文件生成 |
| [deploy](deploy) | Nginx 代理、MySQL 监听范围、应用配置及证书续期钩子 |
