# 纸间 · 校园文创商店

纸间是一个校园文创商店。顾客可以用邮箱注册、登录，在账号页查看当前登录邮箱并退出。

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

打开 <http://localhost:8080/> 浏览商品，或访问 <http://localhost:8080/register> 注册账号。首次启动会创建账号与管理员授权表。在 Windows 上可使用 mvnw.cmd。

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

## 验证

运行 `./mvnw test` 执行注册、登录、会话管理、后台访问控制与商品维护的集成测试，使用独立的 H2 内存数据库。运行 `./mvnw package` 测试并打包。

## 文件说明

| 路径 | 用途 |
| --- | --- |
| src/main/java/cn/zhijian/shop/ShopApplication.java | 应用入口 |
| src/main/java/cn/zhijian/shop/ShopSecurity.java | 账号认证、页面访问控制与密码编码 |
| src/main/java/cn/zhijian/shop/customer/RegistrationController.java | 注册表单校验与顾客写入 |
| src/main/java/cn/zhijian/shop/customer/AccountController.java | 登录页与账号页 |
| src/main/java/cn/zhijian/shop/admin/AdminController.java | 管理后台首页 |
| src/main/java/cn/zhijian/shop/admin/ProductController.java | 商品目录维护 |
| src/main/resources/schema.sql | 账号、管理员授权与商品表 |
| src/main/resources/templates/ | 账号和管理后台页面 |
| src/main/resources/static/css/shop.css | 网站页面样式 |
| src/test/java/cn/zhijian/shop/customer/ | 顾客账号集成测试 |
