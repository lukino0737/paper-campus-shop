# 纸间 · 校园文创商店

《网络应用架构设计与开发》课程实验。作者 GitHub 账号为 lukino0737，姓名和学号待补充。

## 功能进度

第一阶段完成顾客注册。访问首页会进入注册页面。顾客填写邮箱、密码并确认密码后，页面会显示注册结果。系统将邮箱去除首尾空白并转换为小写，数据库用唯一约束防止重复注册。密码使用带随机盐的 PBKDF2 哈希存储。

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

运行 `./mvnw test` 可用独立的 H2 内存数据库执行 4 项 Web 集成测试，覆盖页面和 CSRF 令牌、成功注册与重复邮箱、无效输入以及缺少令牌的提交。运行 `./mvnw package` 可测试并打包。

本阶段另外在 MySQL 8.4 上运行了打包后的应用，使用两个独立会话同时提交大小写不同的同一邮箱。一个会话收到注册成功提示，另一个收到重复邮箱提示。数据库只产生一行记录。

## 文件说明

| 路径 | 用途 |
| --- | --- |
| src/main/java/cn/zhijian/shop/ShopApplication.java | 应用入口 |
| src/main/java/cn/zhijian/shop/RegistrationSecurity.java | 注册页面访问规则、表单保护与密码编码 |
| src/main/java/cn/zhijian/shop/customer/RegistrationController.java | 注册表单校验与顾客写入 |
| src/main/resources/schema.sql | 顾客表和邮箱唯一约束 |
| src/main/resources/templates/register.html | 注册表单和结果反馈 |
| src/main/resources/static/css/shop.css | 注册页面样式 |
| src/test/java/cn/zhijian/shop/customer/RegistrationTests.java | 注册功能集成测试 |
