# QuickDict

Android 平板专用的极简离线听力查词悬浮窗。原生 Kotlin + Android View + SQLite，
无 AI、无广告、无网络权限、无第三方运行时 SDK。不需要离开视频播放器。

## 快速使用

- 在 Android 11（API 30）及以上平板安装 APK；首次打开只需开启悬浮窗权限。
- 建议允许通知，然后点击 **启动悬浮窗**。小圆按钮可拖动，松手自动贴近左/右屏幕边缘并记忆位置。
- 点圆按钮或（可选）在系统无障碍设置中开启 QuickDict 快捷呼出，通过 **Alt + Space** 展开，再按一次立即收起。
- 直接输入英文，↑/↓ 选候选，Enter 查词；Ctrl + S 切换收藏（可直接收藏精确输入或高亮候选，不必先按 Enter），▶ 离线发音。
- Esc、实体键盘的 Back 键、再次 Alt + Space、右上角 −、卡片外点击均立即收起；折叠时不占键盘焦点，正常播放器按键直接传给原应用。
- 右上角 ☰ 进入同一张卡片中的生词本；点击词条回查，× 删除，CSV ↓ 导出。
- 在引导页或持续通知中点击停止可结束服务。

如果系统未提供离线英语语音，请先在系统文字转语音设置里安装或选用离线引擎和英语语音。
Android 13+ 部分侧载设备需要在应用详情页允许受限设置才能启用可选的无障碍服务。
某些 ROM、其他无障碍服务或系统快捷键可能先于应用截获 Alt + Space；点圆按钮始终是备用入口。

## 构建

JDK 17（或兼容版本）、Android SDK Platform 35、Build Tools 35.0.0。
Gradle Wrapper 已固定为 8.9，AGP 8.7.3，Kotlin 2.0.21。
Android Studio 可直接打开仓库根目录；命令行需配置 ANDROID_HOME 或 local.properties。

```bash
git clone https://github.com/Aprivity/search_vocabulary.git
cd search_vocabulary
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Windows 使用 `gradlew.bat`。GitHub Actions 的 **Android build** 工作流自动执行 Python 测试、
Kotlin 单元测试和 Debug APK 构建，生成 `QuickDict-debug` 下载制品。

## 词库

默认已打包**实际 ECDICT 精简词库 40,000 词**，不是 mock。无需联网查询。
词表按 BNC/FRQ 频次排名筛选，保留英文、音标和核心中文释义。
ECDICT 源码/数据来源与 MIT 版权声明见 [third_party](third_party/ECDICT-NOTICE.md)。

```bash
# 重新生成 50 个测试词（覆盖默认数据库）
python3 scripts/build_db.py --mock

# 导入 ECDICT CSV（完整版或自定义最常见词数）
python3 scripts/build_db.py /path/to/ecdict.csv
python3 scripts/build_db.py /path/to/ecdict.csv --max-words 40000

# 不覆盖应用词库，单独生成测试数据库
python3 scripts/build_db.py --mock -o /tmp/test_dict.db

python3 -m unittest discover -s scripts -p 'test_*.py'
```

不需要 Python 第三方依赖。脚本过滤异常/空释义的词条、去重、统一小写键与空白、
清理 ECDICT 的转义换行，并在临时文件完整性检查成功后原子替换目标库。
词库采用只读 SQLite 数据库，首次启动在后台安装至私有目录；生词本是独立 SQLite 数据库，
升级或重建词库不清除收藏。

### 搜索算法

1. 使用主键 `word_key` 的索引范围查询进行实时前缀补全（最多 5 条）。
2. 无前缀命中时，在前六个字符的删除签名索引上检索候选；仅保留长度差 ≤ 1 的词，
   计算编辑距离（插入、删除、替换、相邻两字母转置各算一次），按频率排名返回最多 3 条。
3. 输入变化约 100ms 防抖；单线程后台执行 SQL/纠错、词库安装、收藏与 CSV 导出；
   查询版本号阻止旧结果覆盖新输入。Enter 查精确词或当前高亮的候选。
4. 卡片释义最多显示三行，多余内容省略；收藏 CSV 保存构建时保留的释义文本。

## 目录和关键类

```text
search_vocabulary/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/dict.db
│       │   ├── java/com/aprivity/quickdict/
│       │   │   ├── MainActivity.kt                 # 权限引导和服务开关
│       │   │   ├── accessibility/ShortcutService.kt # Alt+Space，其余按键放行
│       │   │   ├── overlay/OverlayService.kt        # FGS、WindowManager、拖动贴边和状态机
│       │   │   ├── overlay/CardShortcutRouter.kt    # 本地快捷键路由及防重复
│       │   │   ├── overlay/OverlayRoot.kt           # 外部触摸和窗口键盘分发
│       │   │   ├── overlay/OverlayCard.kt           # 查词/生词本、键盘交互和异步 UI
│       │   │   ├── overlay/Ui.kt                    # 原生 View 样式
│       │   │   ├── data/DictionaryRepository.kt      # 只读字典与索引查询
│       │   │   ├── data/Spelling.kt                  # 编辑距离与删除签名
│       │   │   ├── data/VocabularyStore.kt           # 独立持久收藏
│       │   │   ├── data/CsvExporter.kt               # scoped-storage CSV
│       │   │   └── speech/OfflineSpeaker.kt          # 仅选用离线英语 TTS 声音
│       │   └── res/
│       └── test/
├── scripts/build_db.py
├── scripts/test_build_db.py
├── third_party/
├── .github/workflows/android.yml
├── gradle/wrapper/
├── gradlew / gradlew.bat
├── settings.gradle.kts
└── build.gradle.kts
```

## 交互与窗口焦点

| 状态 | 尺寸 | WindowManager Flags |
|---|---|---|
| 折叠 | 40dp 圆形 | FLAG_NOT_FOCUSABLE · FLAG_NOT_TOUCH_MODAL · FLAG_LAYOUT_IN_SCREEN |
| 展开 | 320dp（窄于可用宽度时缩小），高度随内容 | FLAG_NOT_TOUCH_MODAL · FLAG_WATCH_OUTSIDE_TOUCH · FLAG_LAYOUT_IN_SCREEN |

所有状态转换调用 `updateViewLayout`，收起时隐藏软键盘并恢复 NOT_FOCUSABLE；
不会注入按键、读取其他应用的屏幕或记录按键。窗口失去焦点后，由 Android 系统
重新把键盘焦点分发给下层活动窗口。实体键盘可用时不主动弹出软键盘；无实体键盘
时可使用输入法。

CSV 使用 MediaStore Files 向 `Documents/QuickDict/` 导出 UTF-8 BOM、
RFC 4180 风格的 CSV（word、phonetic、translation）；不请求广泛文件权限。
若特定 ROM 拒绝该 Documents 路径，界面会报告失败而非写到其他目录。

## 真机验收清单

建议在横屏 Android 平板、已连接蓝牙或 USB 键盘、底层视频播放器播放的条件下检验：

| 场景 | 预期 |
|---|---|
| 折叠，连续按 Space、←、→ | 播放器收到普通按键，QuickDict 不响应 |
| 拖动小圆并松手 | 贴左/右边缘，横竖屏变化后仍可见 |
| 点击圆按钮 / Alt + Space | 展开卡片，选中旧输入；实体键盘不主动弹 IME |
| 输入 listen | 前缀候选最多 5 条 |
| 输入 vocabulry | 无前缀命中时出现 vocabulary 等最多 3 条纠错候选 |
| ↑/↓、Enter、Ctrl + S、再按一次 Ctrl + S | 选候选、查词、收藏、取消收藏 |
| 输入完整单词后直接 Ctrl + S | 自动查精确词条并切换收藏；有歧义则提示选择候选 |
| 点击 ▶（已安装离线英语语音） | 飞行模式仍可发音 |
| Esc、Back、再次 Alt + Space、−、点卡片外 | 折叠，随后 Space 由底层播放器接收 |
| ☰、×、CSV ↓ | 同卡片显示收藏、删除；共享 Documents 中生成 CSV |
| 停止服务 | 悬浮窗和持续通知消失 |
| 重启应用/替换词库 | 生词本保留 |
