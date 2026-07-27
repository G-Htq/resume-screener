# Ubuntu Docker 自动更新部署教程

适用环境：Mac 上运行的 Ubuntu 虚拟机，Ubuntu 内已安装 Docker 和 Docker Compose v2，服务器上已经部署过一版 `resume-screener`。

更新过程会自动完成：校验压缩包 → 备份旧代码和 PostgreSQL（存在 `pg_dump` 时）→ 保留 `.env`、`uploads/`、`data/` → 构建镜像 → 更新容器 → 健康检查 → 失败自动回滚。

## 使用 1Panel 更新（推荐）

1. 在 1Panel 的“文件”中创建 `/tmp/resume-update`，上传以下三个文件：
   - `resume-screener-*.tar.gz`
   - 同名的 `.tar.gz.sha256`
   - `update-deploy.sh`
2. 在“容器”页面找到旧版应用容器，记下容器名；然后打开 1Panel 的“终端”。
3. 查询该容器原来的安装目录和 1Panel Compose 编排名（把 `旧容器名` 替换为实际名称）：

```bash
docker inspect 旧容器名 --format '{{ index .Config.Labels "com.docker.compose.project.working_dir" }}'
docker inspect 旧容器名 --format '{{ index .Config.Labels "com.docker.compose.project" }}'
```

4. 用查询到的值执行更新。例如安装目录是 `/opt/resume-screener`、编排名是 `resume-screener`：

```bash
bash /tmp/resume-update/update-deploy.sh \
  --archive /tmp/resume-update/resume-screener-YYYYMMDD-HHMMSS.tar.gz \
  --install-dir /opt/resume-screener \
  --project-name resume-screener
```

1Panel 终端通常已经是 root，无需再写 `sudo`。更新过程中不要同时在“编排”页面执行启动、停止或重建。成功后刷新“容器”页面即可，原来的反向代理和域名配置因为端口未改变，不需要重配。

如果第一条查询结果为空，说明旧容器可能不是通过 Compose 创建的。此时先按下文“确认旧版本安装目录”找到真实目录；`--project-name` 可以省略，但必须确认 8080 端口没有另一套旧容器占用。

## 一、需要上传的文件

Windows 项目目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\build-deploy-package.ps1
```

默认在 `release` 目录生成：

```text
resume-screener-YYYYMMDD-HHMMSS.tar.gz
resume-screener-YYYYMMDD-HHMMSS.tar.gz.sha256
update-deploy.sh
Ubuntu自动更新部署教程.md
```

`.env`、数据库文件、简历附件、`node_modules` 和本地构建目录不会进入部署包。

## 二、确认 Ubuntu 虚拟机地址

Ubuntu 中执行：

```bash
hostname -I
```

假设虚拟机地址为 `192.168.64.10`，SSH 用户为 `ubuntu`。如果 Mac 无法访问该地址，请将虚拟机网卡设为“共享网络/NAT”并配置端口转发，或设为“桥接网络”。

## 三、从 Mac 上传更新包

在 Mac 终端进入收到的 `release` 目录：

```bash
scp resume-screener-*.tar.gz resume-screener-*.tar.gz.sha256 update-deploy.sh \
  ubuntu@192.168.64.10:/tmp/
```

登录 Ubuntu：

```bash
ssh ubuntu@192.168.64.10
```

## 四、确认旧版本安装目录

如果以前按本教程部署，默认目录是 `/opt/resume-screener`：

```bash
sudo ls -la /opt/resume-screener
```

不知道旧目录时可查询：

```bash
sudo find /opt /root /home -maxdepth 4 -name docker-compose.yml 2>/dev/null
docker ps --format 'table {{.Names}}\t{{.Image}}\t{{.Status}}'
```

务必把实际旧目录传给 `--install-dir`，否则脚本会把它当作一次新的安装。

## 五、一条命令自动更新

先找出本次包名：

```bash
ls -lh /tmp/resume-screener-*.tar.gz
```

执行更新，将文件名替换为实际名称：

```bash
sudo bash /tmp/update-deploy.sh \
  --archive /tmp/resume-screener-YYYYMMDD-HHMMSS.tar.gz \
  --install-dir /opt/resume-screener
```

脚本成功时最后会显示：

```text
健康检查通过
更新部署成功
访问地址：http://<Ubuntu虚拟机IP>:8080
```

原来的以下内容不会被覆盖：

- `/opt/resume-screener/.env`
- `/opt/resume-screener/uploads/`
- `/opt/resume-screener/data/`
- 宿主 PostgreSQL 数据库

旧版本备份位于：

```text
/opt/resume-screener-backups/YYYYMMDD-HHMMSS/
```

## 六、首次使用脚本时的情况

如果目标目录里没有 `.env`，脚本会复制 `.env.example` 后停止，不会用示例密码启动。编辑配置：

```bash
sudo nano /opt/resume-screener/.env
```

至少确认：

```dotenv
DB_HOST=localhost
DB_PORT=5432
DB_NAME=resume_screener
DB_USER=hr
DB_PASSWORD=实际数据库密码
```

保存后重新执行第五节的更新命令。

AI Key 可以写在 `.env`，也可以部署成功后进入“AI模型配置”页面按租户持久化配置。

## 七、更新后验证

```bash
cd /opt/resume-screener
sudo docker compose ps
sudo docker compose logs --tail=200 app
curl -i http://127.0.0.1:8080/api/auth/check
```

Mac 浏览器访问：

```text
http://192.168.64.10:8080
```

如果 Ubuntu 防火墙已启用：

```bash
sudo ufw allow 8080/tcp
```

建议依次验证：登录 → 简历管理 → 邮件导入 → AI模型配置 → 招聘管理。

## 八、自动备份和回滚

### 1. 数据库备份

Ubuntu 安装了 `pg_dump` 时，脚本会读取旧 `.env` 并生成：

```text
/opt/resume-screener-backups/<时间>/database.dump
```

如未安装：

```bash
sudo apt update
sudo apt install -y postgresql-client
```

确实不需要数据库备份时可显式传入：

```bash
sudo bash /tmp/update-deploy.sh --archive /tmp/部署包.tar.gz \
  --install-dir /opt/resume-screener --skip-db-backup
```

### 2. 自动回滚

新容器启动后，脚本会访问公开静态资源 `/index.html`。规定时间内无法获得正常响应时，会自动恢复旧代码、重建旧镜像并再次检查。

### 3. 手动恢复数据库

数据库迁移后如需恢复，应先停止应用：

```bash
cd /opt/resume-screener
sudo docker compose stop app
PGPASSWORD='数据库密码' pg_restore \
  -h localhost -p 5432 -U hr -d resume_screener \
  --clean --if-exists /opt/resume-screener-backups/<时间>/database.dump
sudo docker compose start app
```

恢复数据库会覆盖业务数据，执行前应再次备份当前数据库。

## 九、常见问题

### `docker compose version` 不存在

安装 Compose v2 插件：

```bash
sudo apt update
sudo apt install -y docker-compose-plugin
```

### Docker 权限不足

教程使用 `sudo bash update-deploy.sh`，脚本内的 Docker 命令会以 root 执行。也可以把当前用户加入 docker 组后重新登录：

```bash
sudo usermod -aG docker "$USER"
```

### 8080 端口已被旧程序占用

```bash
sudo ss -lntp | grep ':8080'
cd /旧版本目录
sudo docker compose down
```

然后重新运行更新脚本。正常情况下，相同 Compose 项目会直接替换旧容器，不需要手动停止。

### Apple Silicon / ARM 虚拟机

执行 `uname -m` 若显示 `aarch64` 属于正常情况。当前 Node、Maven、Eclipse Temurin 基础镜像均支持 ARM64，无需修改 Dockerfile，但首次构建通常需要数分钟。

### 查看更新脚本帮助

```bash
bash update-deploy.sh --help
```
