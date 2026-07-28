# 极简象棋 (XiangQi Pad)

一个功能丰富的 Android 象棋应用，支持本地引擎对弈、联网对战、棋谱管理等功能。

## ✨ 功能特性

### 🎮 对弈功能
- **本地引擎对弈**: 支持 Pikafish、BingHe、EleEye 等 UCCI 引擎
- **云引擎对弈**: 通过 WebSocket 连接云端引擎
- **联网对战**: 实时在线对弈
- **难度调节**: 多级引擎强度可调

### 📚 棋谱管理
- **多格式支持**: XQF、PGN、CBL 等主流棋谱格式
- **棋谱浏览**: 树形结构展示棋谱变着
- **棋谱编辑**: 可视化棋谱编辑器
- **棋谱导入导出**: 支持文件导入导出

### 🤖 AI 分析
- **实时分析**: 引擎实时分析局面
- **分数显示**: 显示局面评估分数
- **推荐着法**: 显示引擎推荐的最佳着法
- **思考过程**: 展示引擎思考路径

### 🎨 界面定制
- **多种皮肤**: 多款棋盘、棋子皮肤可选
- **深色模式**: 支持深色主题
- **自定义背景**: 支持自定义棋盘背景

### 📖 学习功能
- **打谱模式**: 棋谱学习与分析
- **棋谱评论**: 支持添加棋谱注释
- **残局练习**: 内置残局练习题库

## 🛠️ 技术栈

- **语言**: Kotlin
- **UI 框架**: Jetpack Compose + Material 3
- **架构模式**: MVVM
- **依赖注入**: Hilt
- **数据库**: Room
- **网络通信**: OkHttp WebSocket
- **图像加载**: Coil
- **引擎协议**: UCCI (象棋通用引擎接口)

## 📦 项目结构

```
xiangqi-padsvn/
├── app/                    # 主应用模块
│   ├── engine/             # 引擎管理
│   ├── service/            # 服务 (联网、自动对弈)
│   ├── ui/                 # 界面组件
│   └── data/               # 数据管理
├── core/                   # 核心象棋逻辑
│   ├── board/              # 棋盘解析、走法验证
│   ├── book/               # 棋谱哈希、开局库
│   ├── engine/             # 引擎协议
│   └── model/              # 数据模型
├── data/                   # 数据持久化
├── cloud-engine-server/    # 云引擎服务器 (Python)
└── server/                 # 后端服务
```

## 🚀 编译说明

### 环境要求
- Android Studio Hedgehog 或更高版本
- JDK 17
- Android SDK 35

### 编译步骤

1. 克隆项目
```bash
git clone https://github.com/your-username/xiangqi-pad.git
cd xiangqi-pad
```

2. 打开项目
- 使用 Android Studio 打开项目根目录

3. 编译 APK
```bash
# 设置 PATH (Windows)
$env:Path = "C:\msys64\mingw64\bin;C:\msys64\usr\bin;$env:Path"

# 编译 Release 版本
./gradlew assembleRelease --no-daemon
```

4. APK 输出路径
```
app/build/outputs/apk/release/app-release.apk
```

## 📖 使用说明

### 安装
1. 下载 APK 文件
2. 在 Android 设备上安装

### 基本操作
- **新建对弈**: 点击"新建"按钮开始新对局
- **引擎设置**: 在设置中选择引擎和难度
- **棋谱管理**: 在棋谱库中浏览和管理棋谱
- **联网对战**: 在联网页面创建或加入房间

## 🤝 贡献指南

欢迎贡献代码！请遵循以下步骤：

1. Fork 本项目
2. 创建特性分支 (`git checkout -b feature/AmazingFeature`)
3. 提交更改 (`git commit -m 'Add some AmazingFeature'`)
4. 推送到分支 (`git push origin feature/AmazingFeature`)
5. 创建 Pull Request

### 开发规范
- 使用 Kotlin 编写代码
- 遵循 MVVM 架构模式
- 代码注释使用中文
- 提交信息使用中文

## 📄 许可证

本项目采用 GNU Affero General Public License v3.0 (AGPL-3.0) 许可证 - 查看 [LICENSE](LICENSE) 文件了解详情

**重要**: 由于本项目使用了 YOLO11（AGPL-3.0），因此本项目也必须使用 AGPL-3.0 许可证。

## 🙏 致谢

- [Pikafish](https://github.com/official-pikafish/Pikafish) - 象棋引擎
- [Jetpack Compose](https://developer.android.com/jetpack/compose) - UI 框架
- [Material Design 3](https://m3.material.io/) - 设计规范

## 📞 联系方式

- Issues: [GitHub Issues](https://github.com/your-username/xiangqi-pad/issues)

---

**注意**: 本项目仅供学习交流使用，请勿用于商业用途。
