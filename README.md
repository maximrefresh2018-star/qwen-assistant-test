# Генри — Android voice interface

Версия 0.2.0: только полноэкранная процедурная 3D-голограмма, янтарные угловатые электронные цепи, глубина и световые импульсы в ответ на голос; OpenGL ES. Без надписей, внешних HUD и кнопок. Без генеративного ИИ, облачных API, ключей, аккаунтов или доступа к интернету из приложения. Vosk — локальное распознавание русского языка, не модель для ответов.

- Открыть приложение и один раз дать разрешение микрофона.
- Сказать «Генри» или «Джарвис», затем команду: «привет», «кто ты», «сколько времени», «статус».
- Голограмма показывает ожидание, прослушивание и ответ. TTS использует установленный локальный русский голос Android; если его нет, ответ не озвучивается; сведения о состоянии доступны специальным возможностям Android. Микрофон отключается при ответе и при уходе из приложения. Разговоры не записываются.
- В первом прототипе вызов работает в открытом приложении, не с заблокированного экрана и не в фоне.

Изначальная ветка main с Qwen не изменяется. Старые исходники не входят в новую сборку. APK строится только в henry-hologram через GitHub Actions. Модель Vosk Small RU 0.22 (~45 МБ, Apache 2.0) скачивается при сборке с официального сайта и проверяется SHA-256. [Модель](https://alphacephei.com/vosk/models), [Vosk API](https://github.com/alphacep/vosk-api). 

Цель анимации — 60 FPS на Android; сценарий ADB измеряет частоту отрисовки из OpenGL-рендерера и проверяет реальную визуальную смену кадров, а отдельный нативный инструментальный тест проверяет загрузку локальной модели. Плавность на физическом смартфоне и качество распознавания человеческой речи ещё требуют проверки.

### Owner distribution signing
From version 0.4.0 onward, distribute only APKs signed with the same
owner-held key (certificate SHA-256
`c99cb8534b4d185e620237f3dbfd2e9686148c64ff8eacaf1490d3a4286f7156`).
The CI debug APK is for instrumented tests only. After successful QA, use
`tools/sign-distribution.sh INPUT.apk OUTPUT.apk` with `ANDROID_SDK_ROOT`,
`HENRY_SIGNING_KEY` and `HENRY_SIGNING_PASS_FILE` set outside the repository.
The script verifies the signer, alignment and unchanged APK payload.
Keep the key backup private. Preserve applicationId and increase versionCode
for every release. Devices with older ephemeral debug keys require one final
reinstall; later owner-signed releases can update in place.
