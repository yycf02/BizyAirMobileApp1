# BizyAir Mobile App

这是把 `BizyAir Blender Bridge` 的云端生成功能移植到安卓手机的原生 Android 项目。项目使用 Java + Android 原生 View，不依赖第三方库，便于直接在 Android Studio 中打开并打包 APK。

## 已移植功能

- 保存 BizyAir Bearer API Key
- 内置插件中的默认 App 预设
- 添加/刷新社区 App ID，并尝试从 `https://bizyair.cn/community/app/{id}` 提取 `web_app_id` 和 `input_values`
- 同步「我的 App」列表
- 根据 `input_values` 自动生成手机表单：图片、提示词、多行文本、整数、浮点、布尔、下拉菜单
- 本地图片选择与上传：获取上传凭证、OSS STS PUT、提交资源、写回 input_values
- 创建异步任务：`/w/v1/webapp/task/openapi/create`
- 轮询任务详情与结果：`detail` / `outputs`
- 下载图片、视频、GLB/GLTF 等结果文件
- 安卓端结果预览、打开、分享
- 停止任务：`interrupt`

## 已去除 / 手机端替代

- 去除 Blender 视口、安全框、Render Slot、GPU 绘制、Image Editor、材质节点、GLB 导入到 Blender 等专属功能
- 去除切成四份/六份、贴图切块、创建平面、材质连接等桌面 3D 功能
- 手机端用「选择图片」替代 Blender 视口截图 / 渲染结果导入
- GLB/GLTF 结果只下载并调用手机外部 App 打开，不在本 App 内做 3D 编辑

## 打包 APK

1. 用 Android Studio 打开本文件夹 `BizyAirMobileApp`。
2. 等待 Gradle Sync 完成。
3. 连接安卓手机，点击 Run 可直接安装调试版。
4. 要导出 APK：`Build > Generate Signed Bundle / APK > APK`。
5. 输入自己的 BizyAir API Key 后使用。

## 重要说明

BizyAir 接口字段可能会随官网更新变化。如果某个社区 App 无法自动解析参数，可以点「空白高级 JSON」，手动输入 `input_values` JSON，再用对应的 `web_app_id` 生成。
