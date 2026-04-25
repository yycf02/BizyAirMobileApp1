# 在线打包 APK 方法：GitHub Actions

这个压缩包已经加入 `.github/workflows/build-apk.yml`，上传到 GitHub 后可以在线自动打包 APK。

## 步骤

1. 登录 GitHub，新建一个仓库，例如 `BizyAirMobileApp`。
2. 解压本压缩包。
3. 把解压出来的所有内容上传到仓库根目录，必须包含：
   - `.github/workflows/build-apk.yml`
   - `BizyAirMobileApp/`
4. 打开仓库页面，进入 `Actions`。
5. 左侧选择 `Build Android APK`。
6. 点击 `Run workflow`。
7. 等待构建完成后，点进最新一次运行。
8. 页面底部找到 `Artifacts`，下载 `BizyAirMobile-debug-apk`。
9. 解压下载的 artifact，里面就是 `app-debug.apk`。

## 手机安装

安卓手机打开 APK 时，如果提示“不允许安装未知来源应用”，到系统设置里允许浏览器或文件管理器安装未知来源应用即可。

## 注意

- 这个 APK 是 debug APK，可直接安装测试。
- 如果要正式发布到应用商店，需要再做 release 签名 APK/AAB。
