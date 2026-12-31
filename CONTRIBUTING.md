# 参与清欢账本

## 开始前

请先阅读 `AGENTS.md`、`docs/STATE.yaml`、`docs/testing.md` 和 `docs/design.md`。只在活跃目录工作，不改 `build/`、`.gradle/`、`.kotlin/`、真实数据或监督目录。不要提交密钥、账单原件、完整日志或本机路径。

## 分支与工作树

每项工作使用独立分支或 Orca worktree，分支名建议为 `docs/…`、`fix/…` 或 `chore/…`。开始前记录 `git status --short --branch -uall`、`git rev-parse HEAD` 和 `git worktree list`。保留并发工作者的修改，只提交自己负责的路径。不要直接改 `main`，不要 push、强推、删分支或改远端设置。

## 本地门禁

Windows PowerShell 下运行：

```powershell
pwsh -NoProfile -File scripts/agent_acceptance.ps1
.\gradlew.bat :app:lintDebug
```

POSIX shell 可使用 `./gradlew`。根据改动范围再运行相关模块测试、原型检查、PowerShell 语法检查和文档链接检查。把实际命令、退出码、未运行项和失败原因写进提交说明或交接报告，不能把未执行的检查写成通过。

项目规则脚本当前实际检查的编号是 R01、R02、R03、R11、R12、R13、R16、R17、R18。编号不是连续清单，新增规则需同步脚本、测试和文档。

CI 在构建成功或失败后收集五个模块的测试结果和应用 Debug Lint 的 XML、TXT、HTML 报告。只上传通过脱敏和残留复扫的 `sanitized-reports/`，保留 7 天。规则无法识别任意编码或自由文本中的隐私，也不处理控制台日志。测试只用合成数据，不打印凭据。

## 提交与三验

提交前运行 `git diff --check` 和 `git status --short --branch -uall`，检查新增文件和二进制差异。每个候选提交都要由三份独立验收回执按同一基线核对，主开发自检不计入三验。验收完成前保持本地提交即可，不要 push。发布决策、真实设备验收和外部服务凭据由维护者单独确认。

## Issue 与 Pull Request

Issue 使用虚构、最小、可重现的输入。Pull Request 说明范围、风险、测试命令和未覆盖项，并解释任何 CI 行为变化。涉及隐私或安全问题时遵循 `SECURITY.md`，不要在公共 PR 中暴露敏感材料。
