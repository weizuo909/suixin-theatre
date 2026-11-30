# 目录提供方

`SourceCatalog.Source` 是客户端内部的目录接入接口。内置实现 `DemoCatalog` 从 `app/src/main/assets/demo/catalog.json` 读取内容。

| 方法 | 约定 |
| --- | --- |
| `id()` 和 `name()` | 返回稳定来源 ID 和界面显示名。每个来源 ID 在注册列表中唯一 |
| `supports(kind)` | 声明支持的类别：`SHORT`、`SERIES`、`MOVIE` 或 `NEWS` |
| `fetch(filter, page)` | 页码从 1 开始。按筛选返回一页规范化条目，并通过 `Page.more` 声明是否还有下一页 |
| `detail(key)` | 用来源 ID、类别和稳定条目 ID 取得带选集数据的完整作品 |

条目需要 `source_id`、`source_item_id`、`content_kind`、`series_id`、`series_name`。封面和背景可使用 HTTPS 或包内 `file:///android_asset/demo/` 地址。选集 `vid_list` 使用有权分发的 HTTPS 媒体或演示目录的 `asset:///demo/` 媒体。使用 `orientation` 声明 `landscape` 或 `portrait` 时，可参与方向筛选。

在 `CatalogRepository` 的默认 `SourceCatalog` 注册表中加入实现。接口在后台执行，测试可通过注入注册表使用本地样本。来源需要让筛选结果遵循 `CatalogModels.Filter` 的语义，并保持作品和选集标识稳定，以便收藏和续播恢复。
