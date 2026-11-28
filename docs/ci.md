# ADiOS builds and releases

Pull requests into `main` run **Check Android build** on a GitHub-hosted runner with JDK 21. The workflow installs Android SDK Platform 37 and compiles the debug variant. Maintainers can also run it manually from the Actions tab. The separate CodeQL workflow runs on request and analyses GitHub Actions and Kotlin/Java.

Release signing takes place outside the pull-request workflows. For an ADiOS update, build the tagged source with the project signing key, verify the APK and attach it to the matching release in `smartdevuk/ADiOS`. The tag provides the corresponding source. [Build and signing instructions](../README.md#build-from-source)
