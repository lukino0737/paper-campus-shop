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

打开 <http://localhost:8080/register>。首次启动会创建 customers 表。在 Windows 上可使用 mvnw.cmd。

## 验证

运行 `./mvnw test` 执行注册、登录与会话管理的集成测试，使用独立的 H2 内存数据库。运行 `./mvnw package` 测试并打包。

## 文件说明

| 路径 | 用途 |
| --- | --- |
| src/main/java/cn/zhijian/shop/ShopApplication.java | 应用入口 |
| src/main/java/cn/zhijian/shop/ShopSecurity.java | 账号认证、页面访问控制与密码编码 |
| src/main/java/cn/zhijian/shop/customer/RegistrationController.java | 注册表单校验与顾客写入 |
| src/main/java/cn/zhijian/shop/customer/AccountController.java | 登录页与账号页 |
| src/main/resources/schema.sql | 顾客表和邮箱唯一约束 |
| src/main/resources/templates/ | 注册、登录与账号页面 |
| src/main/resources/static/css/shop.css | 注册页面样式 |
| src/test/java/cn/zhijian/shop/customer/ | 顾客账号集成测试 |
