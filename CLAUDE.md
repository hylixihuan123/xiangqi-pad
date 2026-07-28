# 项目配置

## 编译说明
- 只编译签名版（release），不编译debug版
- 编译命令：`./gradlew assembleRelease --no-daemon`
- APK输出路径：`app/build/outputs/apk/release/app-release.apk`

## SVN提交说明
- 每次修改完成后自动提交到SVN
- SVN提交日志必须用中文