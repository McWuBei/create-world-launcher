# CWL · Create World Launcher

[![Status](https://img.shields.io/badge/status-Beta-orange)](#)
[![Version](https://img.shields.io/badge/version-v0.1.0--beta-blue)](#)
[![Java](https://img.shields.io/badge/Java-21+-red)](#)
[![License](https://img.shields.io/badge/license-MIT-green)](LICENSE)

作者 / Author: [McWuBei](https://github.com/McWuBei)

**中文** | **English** (Bilingual below / 中英双语对照)

---

## 简介 / Introduction

**中文：**  
CWL（Create World Launcher）是一个使用 JavaFX 编写的 Minecraft 启动器学习项目，采用 Windows 11 圆角风格界面。项目目标是做成一个轻量、透明、易读的开源启动器原型。

**English:**  
CWL (Create World Launcher) is a Minecraft launcher learning project built with JavaFX and a rounded Windows 11-style UI. The goal is a lightweight, transparent, and readable open-source launcher prototype.

---

## 功能 / Features

| 中文 | English |
| --- | --- |
| 原版版本下载：BMCLAPI 镜像、并发下载、SHA1 校验、Natives 解压 | Vanilla version download: BMCLAPI mirror, concurrent downloads, SHA1 verification, Natives extraction |
| Fabric 安装：自动获取 Profile 并合并版本 JSON | Fabric installation: fetch Profile and merge version JSON automatically |
| 离线账号启动：自动生成离线 UUID | Offline account launch: auto-generate offline UUID |
| 多版本 Java 自动探测：环境变量、release 文件、常见 JDK 路径 | Multi-version Java detection: env vars, `release` file, common JDK paths |
| 设置页：内存、Java 路径、游戏目录、快照开关，保存到 `config.json` | Settings page: memory, Java path, game directory, snapshot toggle, saved to `config.json` |
| 陶瓦联机入口：调用 Terracotta 本地 HTTP API，显示房间码与直连地址 | Terracotta multiplayer entry: talk to Terracotta local HTTP API, show room code and connect URL |
| 启动日志写入文件，避免命令行超长和 IDE 控制台阻塞 | Launch logs written to file, avoids long command lines and IDE console blocking |

---

## 运行环境 / Requirements

**中文：**
- JDK 21 或更高版本
- Maven 3.9+
- JavaFX 21（由 Maven 自动下载）
- 首次运行需联网下载依赖

**English:**
- JDK 21 or newer
- Maven 3.9+
- JavaFX 21 (downloaded automatically by Maven)
- Internet access for first-time dependency download

---

## 构建与运行 / Build & Run

```bash
# 编译 / Compile
mvn clean compile

# 运行启动器 / Run launcher
mvn clean javafx:run

# 打包可执行 jar / Package runnable jar
mvn clean package