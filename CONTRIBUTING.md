# 贡献指南

感谢您对极简象棋项目的关注！我们欢迎任何形式的贡献。

## 如何贡献

### 报告问题

如果您发现了 bug 或有功能建议，请：

1. 检查 [Issues](https://github.com/your-username/xiangqi-pad/issues) 是否已存在相同问题
2. 如果没有，请创建新的 Issue，包含：
   - 清晰的问题描述
   - 复现步骤
   - 期望行为和实际行为
   - 设备信息（Android 版本、设备型号等）
   - 截图或日志（如适用）

### 提交代码

1. **Fork 项目**
   ```bash
   # 在 GitHub 上 Fork 本项目
   ```

2. **克隆到本地**
   ```bash
   git clone https://github.com/your-username/xiangqi-pad.git
   cd xiangqi-pad
   ```

3. **创建特性分支**
   ```bash
   git checkout -b feature/your-feature-name
   ```

4. **进行修改**
   - 遵循代码规范
   - 添加必要的注释
   - 确保代码可以编译

5. **提交更改**
   ```bash
   git add .
   git commit -m "描述你的修改"
   ```
   提交信息请使用中文。

6. **推送到远程**
   ```bash
   git push origin feature/your-feature-name
   ```

7. **创建 Pull Request**
   - 清晰描述修改内容
   - 关联相关 Issue

## 代码规范

### Kotlin 代码风格

- 使用 4 空格缩进
- 遵循 Kotlin 编码约定
- 使用有意义的变量和函数名
- 代码注释使用中文

### 提交规范

- 提交信息使用中文
- 格式：`[模块] 简短描述`
- 例如：`[引擎] 修复 Pikafish 引擎无法加载的问题`

### 架构规范

- 遵循 MVVM 架构模式
- 使用 Hilt 进行依赖注入
- UI 层使用 Jetpack Compose

## 开发环境

### 环境要求

- Android Studio Hedgehog 或更高版本
- JDK 17
- Android SDK 35

### 编译项目

```bash
# Windows
$env:Path = "C:\msys64\mingw64\bin;C:\msys64\usr\bin;$env:Path"

# 编译 Release 版本
./gradlew assembleRelease --no-daemon
```

## 功能模块

### core 模块
- 棋盘解析和验证
- 走法规则
- 棋谱哈希计算

### app 模块
- UI 界面
- 引擎管理
- 网络服务

### data 模块
- 数据持久化
- 设置管理

## 测试

在提交 PR 前，请确保：

1. 代码可以正常编译
2. 基本功能正常运行
3. 没有引入新的警告

## 行为准则

- 尊重所有贡献者
- 接受建设性批评
- 专注于对社区最有利的事情
- 对其他社区成员表示同理心

## 许可证

贡献代码即表示您同意您的代码在 GNU Affero General Public License v3.0 (AGPL-3.0) 下发布。

## 问题？

如果您有任何问题，请通过 Issue 联系我们。
