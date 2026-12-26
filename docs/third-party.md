# 第三方组件与再分发

项目自有代码使用 GPL-3.0-only。下表仅为组件来源索引，不替代各上游许可证，不向第三方组件附加授权。

| 组件 | 位置及来源 | 许可与再分发注意事项 |
| --- | --- | --- |
| Termux 终端模块 | `terminal-emulator/`、`terminal-view/`；[Termux 上游许可及例外](https://github.com/termux/termux-app/blob/master/LICENSE.md) | 上游项目使用 GPLv3-only，Android Terminal Emulator 衍生代码涉及 Apache-2.0。当前内置版本的精确上游修订、所含例外和预编译原生库的源码对应关系仍需核对。 |
| CodeMirror 编辑器 | `app/src/main/assets/editor/`；[CodeMirror](https://codemirror.net/5/) | 附带 [MIT 许可](../app/src/main/assets/editor/LICENSE)。独立插件、语言模式中的原有署名和许可应保留。 |
| Termux 基础环境 | `app/src/main/assets/runtime/termux-bootstrap.tar.gz`；[termux-packages](https://github.com/termux/termux-packages) | 各组件分别授权；归档包含上游包文档。精确上游快照和所有分发二进制对应源码仍需核对。 |
| ADB / Fastboot 与依赖 | 见 [运行时来源说明](../app/src/main/assets/runtime/LICENSES.md) | 当前为第三方工具包中的预编译副本。上游项目链接不证明该副本的构建和再分发来源，不能以本项目许可证替代。 |
| wget、OpenSSL、libuuid | `app/src/main/assets/runtime/wget-arm64.zip`；[构建脚本](../scripts/build-runtime-compat.sh) | 脚本记录了输入包版本及校验值。继续分发前需核对对应源码、补丁和各组件的许可证及通知。 |
| Gradle 与应用依赖 | Gradle Wrapper 和项目的 Gradle 依赖声明 | 沿用各组件原有许可；分发 APK 时还需核对实际打包的依赖及相应通知。 |
| 外部技能和模型服务 | 用户从文件、工作区或在线目录获得 | 外部技能的作者及许可不因导入而改变；目录中的内容不保证都采用开源许可证。模型服务需要用户自己的凭据，并适用服务提供方规则。 |

**源码仓库公开不等于所有历史二进制均已完成授权核验。** 新的公共 APK 或运行时镜像发布前，应锁定内置包的精确来源，补齐必要通知和对应源码或按许可允许的方式提供源码；来源无法确认的副本应替换，不应把这份清单当成分发许可。
