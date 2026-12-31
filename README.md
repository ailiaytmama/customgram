# Customgram

Личный неофициальный клиент Telegram для Android. Работает через Telegram API (TDLib) и входит в экосистему Telegram.

- `core/` — связь с TDLib, модели, медиа, шифрованное хранилище ключей
- `ui/` — темы «Пепел», «Кулон», «Своя» и все экраны
- `jniLibs/arm64-v8a/libtdjni.so` — TDLib 1.8.73, commit 61f2c63ee8aa0020f00d1d937b3eefb47a466767, собрана из официальных исходников с OpenSSL 3.5.10 и NDK 28.2

api_id и api_hash вводятся в приложении, в коде их нет.

Сборка: указать `sdk.dir` в `local.properties`, затем `gradle :app:assembleRelease`.
`customgram.jks` и `keystore.properties` — ключ подписи. Без него новая версия не установится поверх старой. Не публикуй их.
