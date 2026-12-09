# Ubuntu 24.04.3 LTS 在 SmartX 平台安装教程

> 适用镜像：`ubuntu-24.04.3-live-server-amd64.iso`
> 适用平台：SmartX 超融合（CloudTower 管理平台 / SMTX OS 单集群 Web 控制台）
> 目标读者：需要在 SmartX 虚拟化环境里交付一台 Ubuntu 24.04 业务机 / 模板机的运维与开发人员
> 文档版本：v1.0

---

## 目录

1. [规划与前置检查](#1-规划与前置检查)
2. [上传 ISO 镜像到 SmartX](#2-上传-iso-镜像到-smartx)
3. [创建虚拟机](#3-创建虚拟机)
4. [挂载 ISO 并进入安装界面](#4-挂载-iso-并进入安装界面)
5. [Ubuntu Server 24.04.3 逐屏安装](#5-ubuntu-server-24043-逐屏安装)
6. [首次启动与基础配置](#6-首次启动与基础配置)
7. [（可选）安装 GUI 桌面与远程桌面](#7-可选安装-gui-桌面与远程桌面)
8. [安装 QEMU Guest Agent（SmartX 必做）](#8-安装-qemu-guest-agentsmartx-必做)
9. [转模板与批量克隆](#9-转模板与批量克隆)
10. [快照与备份策略](#10-快照与备份策略)
11. [常见问题排查](#11-常见问题排查)
12. [附录：命令速查与校验](#12-附录命令速查与校验)

---

## 1. 规划与前置检查

### 1.1 资源规划表

先在表格里把参数定死，后面所有步骤照表填，避免装到一半来回改。

| 项目 | 建议值 | 说明 |
|---|---|---|
| vCPU | 4 核起 | 纯服务 2 核可跑；带 GUI 或编译建议 4~8 核 |
| 内存 | 8 GB 起 | Server 最小 2 GB；带 GUI 建议 4 GB 以上 |
| 系统盘 | 40 GB（thin provision） | 最小 25 GB，推荐 40 GB 留升级余量 |
| 数据盘 | 按业务，独立虚拟盘 | 便于后续扩容与快照分离 |
| 网卡 | 1 张 virtio-net | 24.04 内核已内置 virtio 驱动 |
| 磁盘控制器 | virtio-scsi 或 virtio-blk | 性能优于 IDE/SATA |
| 网络 | VLAN + 静态 IP | 见 1.2 网络规划 |
| 主机名 | `ubuntu-node-01` | 用业务语义命名 |
| 时区 | `Asia/Shanghai` | 安装时直接选 |

### 1.2 网络规划

| 参数 | 示例值 | 备注 |
|---|---|---|
| IP 地址 | `192.168.10.21/24` | 静态，不用 DHCP |
| 网关 | `192.168.10.1` | 与 SmartX 管理网同 VLAN 或按规划 |
| DNS | `223.5.5.5, 119.29.29.29` | 国内可用 |
| 子网 | `192.168.10.0/24` | |
| VLAN ID | 如 `10` | 在 SmartX 虚拟网络里绑定 |

### 1.3 前置检查清单

- [ ] SmartX 集群剩余 CPU / 内存 / 存储容量足够（`监控 → 集群` 里看余量，别把存储池跑满 80%）
- [ ] 已确认虚拟机要落在哪个存储池（性能层 / 容量层）
- [ ] 已确认 VLAN 与虚拟网络（Virtual Network）已在 SmartX 侧创建
- [ ] 已从清华 / 阿里镜像站下载 `ubuntu-24.04.3-live-server-amd64.iso` 并完成 SHA256 校验（见附录）
- [ ] 有 CloudTower 或 SMTX OS 的**管理员**账号（上传镜像、建虚拟机需要权限）
- [ ] 已规划 IP，且该 IP 未被占用（`ping` + ARP 检查）

### 1.4 ISO 校验（上传前必做）

Windows：

```powershell
certutil -hashfile ubuntu-24.04.3-live-server-amd64.iso SHA256
```

Linux / macOS：

```bash
sha256sum ubuntu-24.04.3-live-server-amd64.iso
```

与官方 `SHA256SUMS` 中对应行比对：

```bash
# 下载校验文件后直接自动校验
curl -O https://releases.ubuntu.com/noble/SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing
```

> 输出 `OK` 才算通过。ISO 损坏会导致安装中途报 squashfs 读错误。

---

## 2. 上传 ISO 镜像到 SmartX

SmartX 有两个入口，取决于你手上是 CloudTower（多集群统一管理）还是单集群 SMTX OS 控制台。**两者只需走一个。**

### 2.1 路径 A：CloudTower 管理平台（推荐）

1. 浏览器打开 CloudTower：`https://<cloudtower-ip>`
2. 登录后进入左侧菜单 **「设置」→「镜像库」**（部分版本叫「虚拟化 → 镜像」）
3. 点 **「上传」** 按钮
4. 在弹窗中填写：
   - **名称**：`ubuntu-24.04.3-live-server-amd64`
   - **类型**：选择 **ISO**（不是「镜像/模板」）
   - **操作系统**：`Linux`，发行版 `Ubuntu`，版本 `24.04`
   - **文件**：点「选择文件」，选中本地 ISO
5. 点「上传」，等待进度条到 100%

> **上传耗时参考**：2.6 GB 左右的 ISO，千兆内网直连约 3~5 分钟，跨机房走管理网可能 10~20 分钟。上传期间不要关页面。

**（如界面支持）设置镜像可见范围**

上传完成后，确认该镜像的「可见范围 / 授权」包含目标集群。多集群环境下如果镜像只在 A 集群，B 集群的虚拟机是选不到这张 ISO 的。

### 2.2 路径 B：SMTX OS 单集群控制台

1. 打开 `https://<smtx-cluster-vip>`
2. 左侧 **「虚拟化」→「镜像」**（或「资源 → 镜像」）
3. **「上传镜像」**
4. 类型选 `ISO`，填名称，选文件，上传
5. 同样核对「存储位置」在哪个存储池

### 2.3 验证上传结果

在镜像列表里应能看到：

| 名称 | 类型 | 大小 | 状态 |
|---|---|---|---|
| ubuntu-24.04.3-live-server-amd64 | ISO | ≈2.6 GB | 正常 / Ready |

状态必须是「正常」而非「上传中」「错误」。若显示错误，重新上传（通常是网络中断导致分片缺失）。

---

## 3. 创建虚拟机

### 3.1 新建虚拟机

**CloudTower 路径**：`虚拟化` → 选中目标集群 → `虚拟机` → `新建虚拟机`
**SMTX OS 路径**：`虚拟机` → `新建`

### 3.2 基础配置页

| 字段 | 填写值 |
|---|---|
| 名称 | `ubuntu-node-01` |
| 描述 | Ubuntu 24.04.3 LTS / 业务用途 / 负责人 |
| 操作系统类型 | Linux |
| 操作系统版本 | Ubuntu 24.04（若有则选，没有选 Ubuntu 64-bit） |
| 位置 | 选择集群 + 目标主机（可留「自动调度」） |

### 3.3 计算配置页

- **CPU**：4 核（勾选「热插拔」若业务允许）
- **内存**：8 GB
- **CPU 绑定 / 内存预留**：一般不需要；延迟敏感型业务再开

### 3.4 存储配置页

| 磁盘 | 大小 | 存储池 | 说明 |
|---|---|---|---|
| 系统盘 | 40 GB | 性能层（SSD） | 承载 `/` 与 `/boot` |
| 数据盘（可选） | 100 GB | 容量层（HDD） | 挂载 `/data`，与系统盘分离 |

**磁盘控制器**：选 `virtio-scsi`（若模板要求 SCSI 直通则按需选 `SCSI` 控制器 + virtio 磁盘）。

> 关键点：控制器必须是 virtio 系列。24.04 内核原生带 `virtio_blk` / `virtio_scsi` / `virtio_net`，选 IDE/SATA 虽然也能装但性能损失大。

### 3.5 网络配置页

1. 点「添加网卡」
2. 选择已创建好的 **虚拟网络**（绑定到含 VLAN 10 的端口组）
3. 网卡类型：**virtio**
4. 若平台支持 MAC 地址手工指定，按需填入；否则自动生成

### 3.6 光驱与启动顺序

1. 「添加设备」→ **CD/DVD 驱动器**
2. 来源选 **ISO 镜像**，选中 `ubuntu-24.04.3-live-server-amd64`
3. **启动顺序**：把 CD/DVD 放到第一位（部分平台叫「第一启动项」），磁盘第二

### 3.7 其他平台选项

| 选项 | 建议 |
|---|---|
| 自动开机 | 安装阶段关掉，装完再开 |
| 高可用（HA） | 生产机建议开启 |
| 虚拟机优先級 | 生产机设为「高」 |
| Guest Agent | 先留空，第 8 节装完再回填 |

点「确认 / 创建」。

### 3.8 确认创建结果

虚拟机列表出现 `ubuntu-node-01`，状态 `已停止 / Powered Off`。

---

## 4. 挂载 ISO 并进入安装界面

### 4.1 开机

选中虚拟机 → 点 **「开机 / 启动」**。

### 4.2 打开控制台

点 **「控制台 / Console / VNC」** 按钮，浏览器会新开一个窗口（noVNC 或原生 VNC）。

> 若控制台白屏或卡住：
> - 换 Chrome / Edge，关闭广告拦截插件
> - 检查浏览器是否允许弹窗
> - 平台侧确认虚拟机所在主机的 VNC 服务正常

### 4.3 GRUB 启动菜单

出现 GRUB 菜单时：

```text
Try or Install Ubuntu Server
Ubuntu Server (safe graphics)
Boot from next volume
UEFI Firmware Settings
```

选第一项 **`Try or Install Ubuntu Server`**，回车。

> 3 秒内不操作会默认进第一项，不用管。

### 4.4 若卡在黑屏 / `Booting from Hard Disk`

说明没从 ISO 启动。回到虚拟机设置：
- 确认 CD/DVD 已挂载且状态为「已连接 / Connected」
- 确认启动顺序 CD/DVD 在硬盘之前
- 强制关机后重新开机（`强制关机` → `开机`）

---

## 5. Ubuntu Server 24.04.3 逐屏安装

以下为 subiquity 安装器（24.04 新版界面）逐屏操作。

### 5.1 语言选择

```text
Please choose your preferred language.
> English
  ...
```

**选 `English`**。

> 不要选中文：中文 locale 在纯字符控制台下会显示为方块，且日志/报错定位困难。中文需求装完后用 `locale` 单独配。

回车确认。

### 5.2 安装器更新提示（若有）

```text
Installer update available
> Continue without updating
  Update to the new installer
```

**选 `Continue without updating`**，避免额外下载时间与不确定性。

### 5.3 键盘布局

```text
Layout: English (US)
Variant: English (US)
```

保持默认，`Done` 回车（Tab 到 `[ Done ]` 再回车）。

### 5.4 安装类型

```text
Type of install
> (X) Ubuntu Server
  ( ) Ubuntu Server (minimized)
```

- 要装常规工具链 → 选 **Ubuntu Server**
- 只跑容器 / 极致精简 → 选 **Ubuntu Server (minimized)**

`Done`。

### 5.5 网络配置（关键步骤）

安装器会自动用 DHCP 拿一个地址，显示为某个 `ens*` / `enp*` 接口。这里改成静态 IP。

1. 选中有 IP 的那个网卡（如 `eno1` / `ens192` / `enp1s0`），回车进入
2. 选 **`Edit IPv4`**
3. `IPv4 Method` 选 **`Manual`**
4. 逐项填写：

| 字段 | 填写 |
|---|---|
| Subnet | `192.168.10.0/24` |
| Address | `192.168.10.21` |
| Gateway | `192.168.10.1` |
| Name servers | `223.5.5.5,119.29.29.29` |
| Search domains | 留空 |

5. `Save` → 回到网络列表
6. **确认接口名**，后面配 netplan / 排查都会用到

> 注意 `Subnet` 必须带 CIDR 前缀（`/24`），只填 `192.168.10.0` 会报错。
> 多个 DNS 用英文逗号分隔，**不要加空格**。

`Done`。

### 5.6 代理配置

```text
Configure proxy
http://<user>:<pass>@<proxy>:<port>
```

内网直连 → **留空**，`Done`。

### 5.7 镜像源（APT 源）

安装器默认用 `http://cn.archive.ubuntu.com/ubuntu` 或 `http://archive.ubuntu.com/ubuntu`。

**改为国内镜像**（速度差异巨大）：

```text
Mirror address: https://mirrors.tuna.tsinghua.edu.cn/ubuntu
```

或：

```text
https://mirrors.aliyun.com/ubuntu
https://mirrors.huaweicloud.com/ubuntu
```

> 安装器会自动补全路径并做连通性测试，测试通过才允许下一步。若报 `no valid mirror`，检查 DNS 与网关是否填对。

`Done`。

### 5.8 存储布局（Guided storage）

```text
Storage configuration
> (X) Use an entire disk
  ( ) Use an entire disk and set up LVM
  ( ) Custom storage layout
```

**推荐选择 `Use an entire disk and set up LVM`**，理由：后续扩容方便、支持快照回滚、可调整逻辑卷。

选中后勾选：

```text
[X] Set up this disk as an LVM group
[ ] Encrypt the LVM group with LUKS     ← 生产环境如无合规要求可不勾
```

进入分区确认页，建议调整：

| 挂载点 | 大小 | 说明 |
|---|---|---|
| `/boot` | 2 GB | 多内核并存需要空间 |
| `/` (root) | 剩余空间的 100% 或留 10% | LVM 下留余量便于快照 |
| swap | 内存 ≤ 8GB 时 2~4 GB；内存大时可用 zram | |

> **swap 建议**：内存 ≥ 16 GB 且为纯服务机，可不建 swap 而改用 `zram`（见 6.4），减少磁盘占用。

**字段说明：**

| 字段 | 含义 |
|---|---|
| `Size` | 分区大小，可写 `40G` / `10G` / `max` |
| `Format` | `ext4` 即可；`xfs` 适合大文件高并发 |
| `Mount` | 挂载点，`/`、`/boot`、`/data` |

确认页会显示「将要格式化的磁盘」，**再核对一次盘符**（`/dev/vda`、`/dev/sda`），防止误格式化数据盘。

`Done` → 弹窗 `Confirm destructive action` → 选 `Continue`。

### 5.9 用户与主机名

| 字段 | 填写 |
|---|---|
| Your name | `ops` |
| Your server's name | `ubuntu-node-01`（与规划一致） |
| Pick a username | `ops` |
| Choose a password | 强密码，16 位以上含大小写数字符号 |
| Confirm your password | 同上 |

`Done`。

> 主机名只用小写字母、数字、连字符，不要用下划线或大写。

### 5.10 Ubuntu Pro（可选）

```text
Configure Ubuntu Pro
> ( ) Enable Ubuntu Pro
  (X) Skip for now
```

无 Pro 订阅 → 选 **`Skip for now`**。

### 5.11 SSH 服务（务必开启）

```text
[X] Install OpenSSH server
```

**勾选**。否则装完只能靠控制台操作，非常不便。

下方「Import SSH identity」：

| 选项 | 场景 |
|---|---|
| `from GitHub` / `from Launchpad` | 团队统一用平台公钥时选 |
| `No` | 用密码登录，后续再发公钥 |

选好后 `Done`。

### 5.12 精选服务（Featured Server Snaps）

```text
[ ] microk8s
[ ] nextcloud
[ ] docker
[ ] ...
```

**全部不勾**，`Done`。Docker 等装完系统后用官方源单独装，snap 版在 SmartX 环境下有权限与路径坑。

### 5.13 执行安装

安装器开始写盘与下载包，进度滚屏显示：

```text
Installing system
...
Configuring apt
Installing GRUB boot loader
...
Installation complete!
```

耗时参考：内网镜像源 5~10 分钟；官方源可能 20 分钟以上。

> 期间**不要**强行关闭控制台窗口。若页面失焦但虚拟机仍在装，可重新打开控制台查看——只要不重启虚拟机就不影响。

### 5.14 重启

出现 `Reboot Now` 时：

1. **先卸载 ISO**：回到 SmartX 虚拟机设置 → CD/DVD → 「断开 / 卸载 / 弹出」，或把启动顺序改回硬盘优先
2. 再在控制台选 `Reboot Now`
3. 首次启动可能出现提示：

```text
Please remove the installation medium, then press ENTER
```

此时 ISO 已卸载，直接回车。

> 若忘记卸载 ISO，重启会又进安装器——别慌，强制关机、卸载 ISO、再开机即可，磁盘上的系统已经装好。

---

## 6. 首次启动与基础配置

### 6.1 登录

在 SmartX 控制台看到：

```text
ubuntu-node-01 login:
```

用 5.9 创建的用户（`ops`）登录。

### 6.2 网络验证

```bash
ip -br a
# 期望：ens*/enp*  UP  192.168.10.21/24

ip route
# 期望：default via 192.168.10.1

ping -c 3 192.168.10.1
ping -c 3 223.5.5.5
ping -c 3 mirrors.tuna.tsinghua.edu.cn
```

三条 ping 分别验证：二层可达 → 出网 → DNS 解析。

远程 SSH 验证（从你自己电脑）：

```bash
ssh ops@192.168.10.21
```

### 6.3 系统更新

```bash
sudo apt update
sudo apt full-upgrade -y
sudo apt install -y curl wget vim htop net-tools chrony
```

### 6.4 时区与时间同步

```bash
sudo timedatectl set-timezone Asia/Shanghai
sudo timedatectl set-ntp true
timedatectl
# 期望：Time zone: Asia/Shanghai (CST, +0800)
#       System clock synchronized: yes
```

### 6.5 禁用 swap 或启用 zram（二选一）

**方案 A：禁用 swap（内存充足的服务机）**

```bash
sudo swapoff -a
sudo sed -i '/ swap / s/^/#/' /etc/fstab
```

**方案 B：启用 zram（内存压缩，推荐小内存机）**

```bash
sudo apt install -y zram-tools
echo -e "ALGO=zstd\nPERCENT=25" | sudo tee /etc/default/zramswap
sudo systemctl restart zramswap
zramctl
```

### 6.6 SSH 加固

```bash
# 禁用 root 直登与密码登录（先确保公钥已就位！）
sudo mkdir -p /etc/ssh/sshd_config.d
sudo tee /etc/ssh/sshd_config.d/10-hardening.conf > /dev/null <<'EOF'
PermitRootLogin no
PasswordAuthentication no
PubkeyAuthentication yes
MaxAuthTries 3
ClientAliveInterval 300
EOF
sudo sshd -t && sudo systemctl reload ssh
```

> 改之前务必先用新密钥在**另一个终端**验证能登录成功，再关密码登录，否则会把自己锁在外面。

### 6.7 防火墙

```bash
sudo ufw allow 22/tcp
sudo ufw enable
sudo ufw status verbose
```

### 6.8 日志与文件描述符调优（按需）

```bash
# 提高文件句柄上限
sudo tee /etc/security/limits.d/90-nofile.conf > /dev/null <<'EOF'
* soft nofile 65535
* hard nofile 65535
EOF
```

`sudo reboot` 生效。

---

## 7. （可选）安装 GUI 桌面与远程桌面

Server 版默认**没有**图形界面。若需要图形页面（浏览器、IDE、部分桌面工具），按下面步骤装。

### 7.1 安装轻量桌面

```bash
sudo apt update
sudo apt install -y ubuntu-desktop-minimal
# 或更轻量：
# sudo apt install -y xubuntu-desktop      # XFCE，约 1 GB
# sudo apt install -y lubuntu-desktop      # LXQt，最省资源
```

> `ubuntu-desktop-minimal` 基于 GNOME，装完约占用 1.5~2 GB。虚拟机内存建议提到 4 GB 以上。

### 7.2 设置开机进图形

```bash
sudo systemctl set-default graphical.target
sudo systemctl enable gdm3
```

### 7.3 通过 SmartX 控制台看桌面

重启后打开 SmartX 控制台，即可看到 GDM 登录界面。

> 控制台分辨率若异常（黑屏 / 只显示一部分），在 GRUB 里加内核参数：
> ```bash
> sudo sed -i 's/^GRUB_CMDLINE_LINUX_DEFAULT=.*/GRUB_CMDLINE_LINUX_DEFAULT="quiet splash video=1920x1080"/' /etc/default/grub
> sudo update-grub
> ```

### 7.4 装 XRDP 走远程桌面（比 VNC 好用）

```bash
sudo apt install -y xrdp
sudo systemctl enable --now xrdp
sudo ufw allow 3389/tcp
```

**关键坑**：GNOME + xrdp 会出现黑屏 / 立刻断开，原因是 XRDP 会话没有正确加载桌面。修复方式：

```bash
# 方案一：给 xrdp 用户配 Xsession
echo "gnome-session" > ~/.xsession
chmod +x ~/.xsession

# 方案二（更稳）：改 /etc/xrdp/startwm.sh，在 test -x /etc/X11/Xsession 之前插入
sudo sed -i '/^test -x \/etc\/X11\/Xsession/i unset DBUS_SESSION_BUS_ADDRESS\nunset XDG_RUNTIME_DIR\n. /etc/profile\nXAUTHORITY=$HOME/.Xauthority\nexport XAUTHORITY' /etc/xrdp/startwm.sh

sudo systemctl restart xrdp
```

然后用 Windows「远程桌面连接」或 macOS Microsoft Remote Desktop 连 `<虚拟机IP>:3389`，选 `Xorg` 会话登录。

### 7.5 桌面版注意事项

- GUI 会显著增加内存与 CPU 占用，SmartX 侧记得同步上调虚拟机配置
- 桌面环境与 `ufw` 无冲突，但 `gdm3` 会占用 177/6000 附近端口，与业务端口规划避开
- 生产机**不建议**装完整 `ubuntu-desktop`（会拉入大量无用包），用 `-minimal` 或 XFCE

---

## 8. 安装 QEMU Guest Agent（SmartX 必做）

没装 agent，SmartX 拿不到虚拟机内部 IP、不能优雅关机、不能做应用一致性快照。

### 8.1 安装

```bash
sudo apt update
sudo apt install -y qemu-guest-agent
sudo systemctl enable --now qemu-guest-agent
systemctl status qemu-guest-agent --no-pager
```

### 8.2 在 SmartX 侧启用

1. 虚拟机关机
2. 虚拟机设置 → 「高级设置 / 其他」→ 勾选 **「启用 QEMU Guest Agent / 客户机代理」**
3. 开机
4. 回到虚拟机详情页，几十秒后应能看到 **Guest IP** 与 Guest OS 信息

### 8.3 验证

```bash
# 通道设备是否存在（virtio 串口）
ls -l /dev/virtio-ports/
# 期望：org.qemu.guest_agent.0

# 直接查询 agent 是否响应
sudo virsh qemu-agent-command  # 若无 libvirt 可跳过
qemu-ga --version
```

在 SmartX 界面看到虚拟机内部 IP 即代表打通。

### 8.4 顺带装 cloud-init（若要做模板）

```bash
sudo apt install -y cloud-init
sudo cloud-init clean
sudo truncate -s 0 /etc/machine-id
```

> 做模板机时**必须**执行上面两条清理，否则克隆出来的机器 machine-id 相同、netplan 配置被沿用，会出现 IP 冲突。

---

## 9. 转模板与批量克隆

### 9.1 制作模板前的清理清单

```bash
# 1. 清空 apt 缓存
sudo apt clean

# 2. 清空日志
sudo journalctl --rotate && sudo journalctl --vacuum-time=1s

# 3. 清历史命令
history -c && cat /dev/null > ~/.bash_history

# 4. 清理 machine-id 与 cloud-init 状态
sudo cloud-init clean --logs
sudo truncate -s 0 /etc/machine-id

# 5. 清理 netplan 里的固定 IP（如需克隆后重新配）
sudo rm -f /etc/netplan/50-cloud-init.yaml
# 注意：删了就没网了，确认有控制台可用再操作

# 6. 关机
sudo poweroff
```

### 9.2 转模板

**CloudTower**：虚拟机列表 → 选中 → 更多 → **「转为模板」**
**SMTX OS**：虚拟机 → 右键 → **「转换为模板」**

### 9.3 从模板克隆

新建虚拟机时来源选「模板」，克隆类型：

| 类型 | 特点 | 适用 |
|---|---|---|
| 完整克隆 | 独立磁盘，互不影响 | 生产机 |
| 链接克隆 | 秒级创建，共享基础盘 | 测试 / 临时环境 |

克隆后通过 cloud-init 或手动改主机名与 IP：

```bash
sudo hostnamectl set-hostname ubuntu-node-02
sudo vi /etc/netplan/50-cloud-init.yaml
sudo netplan apply
```

---

## 10. 快照与备份策略

| 动作 | 频率 | 说明 |
|---|---|---|
| 快照（Snapshot） | 变更前手动 | 装软件、改配置前打一个，回滚秒级 |
| 备份（Backup） | 每日 | 走 SmartX 备份策略，保留 7~30 天 |
| 异地复制 | 每周 | 关键业务机做远程复制 |

**注意**：装完 Guest Agent 后，快照才能做到「应用一致性」；否则只是崩溃一致性快照。

---

## 11. 常见问题排查

### 11.1 开机直接进 GRUB，找不到系统

**原因**：ISO 仍挂载且启动顺序优先。
**处理**：虚拟机设置 → CD/DVD 断开 → 启动顺序改硬盘优先 → 重启。

### 11.2 安装器报 `Failed to detect one or more network interfaces`

**原因**：网卡类型选了非 virtio（如 e1000 部分老版本）或虚拟网络未绑定。
**处理**：关机 → 网卡改为 `virtio` → 确认绑定到有效虚拟网络 → 重启。

### 11.3 安装中途报 `squashfs read error` / `I/O error`

**原因**：ISO 损坏或上传不完整。
**处理**：本地重新校验 SHA256 → 删除平台镜像 → 重新上传。

### 11.4 装完 ping 不通网关

逐层排查：

```bash
ip -br a                 # 网卡是否 UP、IP 是否正确
ip route                 # 默认路由是否存在
sudo netplan get         # netplan 配置是否符合预期
sudo netplan apply       # 重新应用
sudo cat /var/log/syslog | grep -i netplan
```

平台侧再确认：虚拟网络 VLAN 与物理交换机端口 VLAN 一致、MAC 未冲突、未被安全组/防火墙拦截。

### 11.5 DNS 解析失败但能 ping 通 IP

```bash
cat /etc/resolv.conf
resolvectl status
```

`/etc/resolv.conf` 若是符号链接到 `systemd/resolve.conf`，要改 netplan 里的 `nameservers` 再 `netplan apply`，直接改文件会被覆盖。

### 11.6 磁盘只识别到一半容量

**原因**：建虚拟机后又在平台侧扩了盘，但系统内没重扫。
**处理**：

```bash
# virtio 盘
echo 1 | sudo tee /sys/class/block/vda/device/rescan
# 然后扩分区与文件系统
sudo growpart /dev/vda 3
sudo resize2fs /dev/vda3         # ext4
# 或 sudo xfs_growfs /              # xfs
```

LVM 场景：

```bash
sudo pvresize /dev/vda3
sudo lvextend -l +100%FREE /dev/ubuntu-vg/ubuntu-lv
sudo resize2fs /dev/ubuntu-vg/ubuntu-lv
```

### 11.7 SmartX 看不到虚拟机 IP

**原因**：Guest Agent 未装或未启用。
**处理**：回到第 8 节，装 `qemu-guest-agent` 并在平台侧勾选启用，然后**关机再开机**（不是重启）。

### 11.8 控制台黑屏但有响应

```bash
# 换个 TTY 试试
Ctrl + Alt + F2
```

或从 SSH 进去重装显示驱动 / 调整 GRUB `video=` 参数。纯 Server 无 GUI 时黑屏多为虚拟显示设备问题，`Ctrl+Alt+F1` 切回即可。

### 11.9 `apt update` 报 `Release file is not valid yet`

**原因**：虚拟机时间不对（BIOS 时间偏差）。
**处理**：

```bash
sudo timedatectl set-ntp true
sudo systemctl restart systemd-timesyncd
```

若仍失败，临时加参数：`sudo apt -o Acquire::Check-Valid-Until=false update`，但根因仍是时间，必须修好。

---

## 12. 附录：命令速查与校验

### 12.1 官方下载地址

| 用途 | 地址 |
|---|---|
| 官方目录 | https://releases.ubuntu.com/noble/ |
| 清华镜像 | https://mirrors.tuna.tsinghua.edu.cn/ubuntu-releases/24.04/ |
| 阿里镜像 | https://mirrors.aliyun.com/ubuntu-releases/24.04/ |
| 华为镜像 | https://mirrors.huaweicloud.com/ubuntu-releases/24.04/ |
| 中科大镜像 | https://mirrors.ustc.edu.cn/ubuntu-releases/24.04/ |

文件名：`ubuntu-24.04.3-live-server-amd64.iso`（大小约 2.6 GB）

### 12.2 校验命令

```powershell
# Windows
certutil -hashfile ubuntu-24.04.3-live-server-amd64.iso SHA256
```

```bash
# Linux / macOS
sha256sum ubuntu-24.04.3-live-server-amd64.iso
```

```bash
# 自动比对官方清单
curl -O https://releases.ubuntu.com/noble/SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing
```

### 12.3 APT 换源（装完后手改）

```bash
sudo cp /etc/apt/sources.list.d/ubuntu.sources /etc/apt/sources.list.d/ubuntu.sources.bak
sudo sed -i 's|http://archive.ubuntu.com/ubuntu|https://mirrors.tuna.tsinghua.edu.cn/ubuntu|g; s|http://security.ubuntu.com/ubuntu|https://mirrors.tuna.tsinghua.edu.cn/ubuntu|g' /etc/apt/sources.list.d/ubuntu.sources
sudo apt update
```

> 24.04 使用新的 `.sources`（deb822）格式，不再是 `sources.list`。

### 12.4 系统信息速查

```bash
lsb_release -a                 # 发行版版本
uname -r                       # 内核版本
hostnamectl                    # 主机名 / 内核 / 架构
ip -br a                       # 所有网卡与 IP
ss -tlnp                       # 监听端口
systemctl --failed             # 失败的服务
df -hT                         # 磁盘与文件系统
lsblk -f                       # 块设备与挂载
free -h                        # 内存
```

### 12.5 安装完成自检清单

- [ ] `lsb_release -a` 显示 `Ubuntu 24.04.3 LTS`
- [ ] `ip -br a` 显示规划中的静态 IP
- [ ] `ping` 网关、公网 IP、域名均通
- [ ] `ssh ops@<IP>` 从外部可登录
- [ ] `timedatectl` 时区为 `Asia/Shanghai`，时间已同步
- [ ] `systemctl status qemu-guest-agent` 为 `active (running)`
- [ ] SmartX 虚拟机详情页能看到 Guest IP
- [ ] `sudo ufw status` 为 active 且仅放行必要端口
- [ ] `apt update && apt full-upgrade` 无报错
- [ ] 已打第一个快照，命名规范（如 `post-install-20260101`）

---

## 变更记录

| 版本 | 日期 | 变更内容 | 作者 |
|---|---|---|---|
| v1.0 | 2026-12-02 | 首版：SmartX 平台 Ubuntu 24.04.3 Server 安装全流程 | - |
