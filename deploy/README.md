# 单机 HTTPS 部署

适用于 Ubuntu 24.04 上的独立站点。应用、MySQL 和 Nginx 在同一台主机运行。应用由 `paper-campus.service` 管理，并已按照[部署指南](../docs/deployment.md)初始化数据库。服务从 `/etc/paper-campus/shop.env` 读取凭据，文件由 root 持有，权限为 600。

## 服务配置

将下列文件放到对应位置。配置中的站点域名为示例，应替换为证书使用的实际域名。

| 文件 | 安装路径 | 作用 |
| --- | --- | --- |
| `mysql-local.cnf` | `/etc/mysql/mysql.conf.d/paper-campus-local.cnf` | MySQL 经典协议与 X 协议仅监听本机 |
| `paper-campus.conf` | `/etc/systemd/system/paper-campus.service.d/20-web.conf` | 应用仅监听本机，识别反向代理的 HTTPS 请求，限制线程数和连接池大小 |
| `paper-campus.nginx` | `/etc/nginx/sites-available/paper-campus-https` | HTTPS 反向代理、登录与注册限速、证书验证路径 |
| `reload-nginx` | `/etc/letsencrypt/renewal-hooks/deploy/50-paper-campus` | 证书续期成功后检查配置并重新加载 Nginx，权限为 755 |

应用的数据库连接地址应使用 `127.0.0.1`。调整 MySQL 监听地址前，先确认没有远程数据库客户端依赖此实例。更改数据库和应用配置后执行以下检查和重启操作。

```sh
sudo mysqld --validate-config --user=mysql &&
sudo systemctl daemon-reload &&
sudo systemctl stop paper-campus &&
sudo systemctl restart mysql &&
sudo systemctl start paper-campus
```

等待应用启动后，运行 `curl -fsS http://127.0.0.1:8080/` 检查首页。小内存主机可通过 `free -h` 和 `swapon --show` 检查内存和交换空间。

## 启用站点

1. 域名指向主机公网 IP，仅对外开放 Web 所需的 80 和 443 端口，管理端口按来源放行。
2. 首次签发证书时，先通过 HTTP 站点提供 `/var/www/html/.well-known/acme-challenge/`。确认外网能读取该目录下的验证文件，再使用 Certbot 的 webroot 模式申请证书。已有证书可通过 `sudo certbot certificates` 核对域名和证书路径。
3. 替换模板内所有 `shop.example.org`，核对证书路径。保存原站点配置，启用新站点的符号链接并停用 Ubuntu 默认站点的符号链接。此模板接管默认虚拟主机，在共享服务器上使用前应先处理已有的默认站点。
4. 执行 `sudo nginx -t && sudo systemctl reload nginx`。若检查失败，恢复原站点链接并重新检查。
5. 安装续期脚本后启用 `certbot.timer`，运行 `sudo certbot renew --dry-run --run-deploy-hooks` 验证自动续期和 Nginx 重载。保留 HTTP 验证路径供后续续期使用。

## 验收

- 从外部网络访问 HTTP 首页，应跳转至同域名 HTTPS 地址并保留查询参数。匿名访问 `/admin` 应跳转到 HTTPS 登录页。
- 按[部署指南](../docs/deployment.md)检查管理员授权、商品维护、顾客下单、模拟支付、确认发货和销售报表。仅在配置 SMTP 后核对真实收件箱。
- 通过 `systemctl is-active nginx mysql paper-campus certbot.timer` 检查服务状态。若出现 502，先核对应用本机响应，再查看 `sudo journalctl -u paper-campus -n 50`。
