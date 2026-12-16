# entinyflow-videofeed

为 [inugram](https://github.com/teidesu/inugram) / entinyFlow 打造的 TikTok 风格竖屏视频流插件——无需修改 app 源码，直接安装即可使用。

从你选择的群组和频道本地消息数据库中提取视频，随机打乱后无重复发牌。支持按时长、文件大小、方向和网络筛选；可单独选择视频源；支持相册缩略图条；播放器采用 stock 风格控件。

## 目录结构

```
src/videofeed/index.ts   插件入口：manifest + 全局抽屉菜单动作
src/assets/feed.dex      编译后的 Kotlin feed 代码（构建产物，已提交）
dex/src/app/entinyflow/videofeed/
                        Kotlin 源码（engine、cell、window、设置页）
dex/build.sh            kotlinc -> jar -> d8 管线
dex/gen-classpath.py    为本地 entinyFlow checkout 重新生成 dex/classpath.txt
inu.config.ts           @inugram/cli 插件配置
```

## 工作原理

插件是一个轻量 TypeScript shim。首次使用时调用 `inu.jvm.loadDex()` 加载捆绑的 `feed.dex`，然后通过 `inu.jvm.cls(...).callStatic(...)` 调用 `app.entinyflow.videofeed.FeedPlugin.open(account)`。dex 的 classloader 以 app classloader 为父级，因此 Kotlin 代码可直接链接 `org.telegram.*` 类——feed 使用的就是 entinyFlow fork 中内置的同一份代码（上游路径 `src/fork/{helpers,ui}/videofeed`）。

fork 独有的依赖已替换为 dex 内的小型 shim：

| fork 依赖 | 插件 shim |
| --- | --- |
| `InuPrefs` | `FeedPrefs`（相同 SharedPreferences API） |
| `InuUtils.generateId` | `FeedIds` |
| `BookmarksHelper` + `inu_bookmarks` 表 | `FeedBookmarks`（插件私有 sqlite 数据库） |
| `R.string.Inu*` | `S`（en/uk/zh 字符串运行时解析） |
| `SettingsPageActivity` | `FeedSettingsPage`（精简版 `UniversalFragment` 基类） |

## 要求

- inugram 或 entinyFlow 且启用插件引擎（设置 > 插件）
- 授权：`account.read`、`unsafe.jvm`（危险级——加载 dex 必需）

## 开发

```bash
pnpm install

# 从 Kotlin 源码重新构建 feed.dex——需要本地 entinyFlow checkout
# 且已构建 worktree 及 gradle 缓存；见 dex/gen-classpath.py
pnpm dex

pnpm build     # 生成 dist/videofeed.inu.js
pnpm dev       # 构建 dex + 热重载到运行中的 app（--app com.entinyflow.app）
pnpm push      # 一次性安装/更新到设备
pnpm check     # manifest + 类型检查
```

## CI

- `.github/workflows/build.yml` — 每次 push/PR 运行 `pnpm build`，产出 `videofeed.inu.js` artifact
- `.github/workflows/dex.yml` — `dex/**` 变更时在 CI 上从 Kotlin 源码重编 `feed.dex` 并自动提交回仓库；需要 classpath 快照（见下）
- `.github/workflows/release.yml` — 手动触发（Actions → Release plugin → Run workflow）：自动在最新 `v*` tag 基础上递增版本号（patch/minor/major 或指定版本），同步 `package.json` 与插件 manifest，同步提交打 tag，构建并创建 GitHub Release 附带 `videofeed.inu.js`

### classpath 快照

`feed.dex` 的编译 classpath 是 entinyFlow 构建产物 + gradle 依赖（约 300MB），无法在 CI 从源码重建。为此把编译所需的 class 合并成 `dex/classpath-snapshot.jar`（约 133MB），作为 `classpath-base` release 的 asset 发布，CI 直接下载。

本地重新生成（需要已构建的 entinyFlow worktree）：

```bash
cd dex
python gen-classpath.py              # 生成 classpath.txt
python make-classpath-snapshot.py    # 生成 classpath-snapshot.jar
gh release upload classpath-base classpath-snapshot.jar --clobber
```

对于 stock inugram（`ua.entaytion.entinygram`），使用 `--app ua.entaytion.entinygram`。

## 注意事项

- `feed.dex` 已提交，因此 `inu build`/`push` 无需 Kotlin 工具链即可运行；编辑 `dex/src/**` 后请运行 `pnpm dex`
- dex 针对 entinyFlow 的构建产物编译——stock inugram 可能缺少 fork 新增的成员，发布到上游前请先测试
- 插件已针对 stock inugram 做兼容处理：禁用 Kotlin 参数/接收者/调用断言，添加 Java shim 补齐缺失的 stdlib 类，并 vendored PagerSnapHelper.dex
