# 开源准备指南

## 已完成的工作

### 1. 清理临时文件
- [x] 删除备份文件 (`.ab`, `.tar`)
- [x] 删除日志文件 (`build_log*.txt`, `C:tmp*.txt`)
- [x] 删除临时目录 (`pengfei_extracted/`, `opencv-mobile-ref/`, `tmp/`)
- [x] 删除调试脚本 (`admin_server_server.py`, `deep_examine*.py` 等)
- [x] 删除临时文件 (`*.png`, `*.xml`, `*.zip`)

### 2. 创建开源文件
- [x] `README.md` - 项目介绍、功能说明、编译方法
- [x] `LICENSE` - Apache License 2.0 许可证
- [x] `CONTRIBUTING.md` - 贡献指南
- [x] `.gitignore` - 更新 Git 忽略规则

## 需要手动处理的事项

### 1. 签名密码处理

`app/build.gradle.kts` 中包含签名密码：
```kotlin
storePassword = "xiangqi123"
keyPassword = "xiangqi123"
```

**建议方案**：
1. 使用 `local.properties` 存储签名密码
2. 或使用环境变量
3. 或创建示例签名配置文件

### 2. 服务器地址配置

代码中包含服务器地址：
- `cloud-engine-server/` 中的服务器配置
- `server/` 目录中的后端服务

**建议**：
- 提供配置示例文件
- 或移除硬编码的服务器地址

### 3. 初始化 Git 仓库

```bash
# 初始化 Git
git init

# 添加文件
git add .

# 首次提交
git commit -m "初始提交：极简象棋开源版本"
```

### 4. 创建 GitHub 仓库

1. 在 GitHub 上创建新仓库
2. 添加远程仓库：
```bash
git remote add origin https://github.com/your-username/xiangqi-pad.git
```

3. 推送代码：
```bash
git push -u origin main
```

## 敏感信息检查清单

- [ ] 签名密码 (build.gradle.kts)
- [ ] 服务器地址
- [ ] API 密钥
- [ ] 数据库密码
- [ ] 用户凭据

## 注意事项

1. **不要提交**：
   - 签名密钥文件 (`.keystore`, `.jks`)
   - `local.properties`
   - 环境变量配置

2. **可以提交**：
   - 源代码
   - 配置文件模板
   - 文档
   - 资源文件（非敏感）

3. **开源后**：
   - 定期更新依赖
   - 及时修复安全漏洞
   - 响应社区反馈
