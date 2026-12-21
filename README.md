# NekoBox for Android (Custom Build)

[![API](https://img.shields.io/badge/API-21%2B-brightgreen.svg?style=flat)](https://android-arsenal.com/api?level=21)
[![Releases](https://img.shields.io/github/v/release/yueyingzxq/NekoBoxForAndroid)](https://github.com/yueyingzxq/NekoBoxForAndroid/releases)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-orange.svg)](https://www.gnu.org/licenses/gpl-3.0)

sing-box / universal proxy toolchain for Android (personal maintained fork).

一款基于 sing-box 的 Android 通用代理客户端（个人定制维护版）。

## 下载 / Downloads

[![GitHub All Releases](https://img.shields.io/github/downloads/yueyingzxq/NekoBoxForAndroid/total?label=downloads-total&logo=github&style=flat-square)](https://github.com/yueyingzxq/NekoBoxForAndroid/releases)

[GitHub Releases 下载](https://github.com/yueyingzxq/NekoBoxForAndroid/releases)

## 主要特性 / Features

- 使用固定永久签名证书构建，后续版本支持在应用内直接下载并覆盖安装更新。
- 支持现代 Xray-core（>= v26.9.8）REALITY（`X25519MLKEM768` + `uTLS v1.9` + `ClientVer 1.8.2`）。
- 针对移动网络 ECMP 绕路提供优选直连加速与 Hysteria 2 守护开关。
- 修复 `VpnService` 启动时底层网络竞态、切网残留句柄及 DNS 回环超时问题。
- 应用内「关于」页面支持一键检查更新并直接下载安装匹配当前设备架构的 APK。

## 支持的代理协议 / Supported Proxy Protocols

* SOCKS (4/4a/5)
* HTTP(S)
* SSH
* Shadowsocks
* VMess
* Trojan
* VLESS
* AnyTLS
* ShadowTLS
* TUIC
* Hysteria 1/2
* WireGuard
* Trojan-Go (trojan-go-plugin)
* NaïveProxy (naive-plugin)
* Mieru (mieru-plugin)

## 支持的订阅格式 / Supported Subscription Format

* Shadowsocks, ClashMeta, v2rayN
* sing-box outbound

仅支持解析出站（节点），分流规则等信息会被忽略。

## Credits

Core:

- [SagerNet/sing-box](https://github.com/SagerNet/sing-box)

Android GUI:

- [shadowsocks/shadowsocks-android](https://github.com/shadowsocks/shadowsocks-android)
- [SagerNet/SagerNet](https://github.com/SagerNet/SagerNet)

Web Dashboard:

- [Yacd-meta](https://github.com/MetaCubeX/Yacd-meta)
