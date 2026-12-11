# Настройка автообновлений

Приложение проверяет публичные релизы репозитория `Le0n1Dos/calendar-hotspot-updates` и ищет asset `app-release.apk`. Номер версии берётся из тега вида `v7`, `v8`, etc.

## 1. Создать публичный репозиторий обновлений

Создать пустой public repository:

`https://github.com/new`

Имя: `calendar-hotspot-updates`

Не добавлять README, License или .gitignore.

## 2. Создать токен на публикацию релизов

Создать Fine-grained personal access token в GitHub Settings → Developer settings → Personal access tokens.

Repository access: Only select repositories → `calendar-hotspot-updates`.

Repository permissions: Contents → Read and write.

Добавить полученный токен в приватном `calendar-redirector`:
Settings → Secrets and variables → Actions → New repository secret.

Name: `RELEASE_REPO_TOKEN`

Value: токен.

## 3. Добавить ключ подписи

Сохранить выданный владельцу файл `calendar-hotspot-release.jks` в безопасном месте. Никогда не добавлять его в Git и не загружать в публичный репозиторий.

Для Windows PowerShell (если файл находится в C:\platform-tools) выполнить:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes('C:\platform-tools\calendar-hotspot-release.jks')) | Set-Clipboard
```

В приватном `calendar-redirector` создать GitHub Actions secret:

Name: `SIGNING_KEYSTORE_BASE64`

Value: вставить содержимое буфера обмена.

Создать ещё один secret:

Name: `SIGNING_STORE_PASSWORD`

Value: пароль, выданный вместе с keystore.

## 4. Запуск сборки

После сохранения всех трёх secrets открыть Actions → Build and publish Calendar Hotspot APK → Run workflow.

Workflow соберёт APK с постоянной подписью, загрузит его в artifacts приватного репозитория и создаст публичный release в `calendar-hotspot-updates`.

## Важно

- Установленный ранее APK был подписан временным debug-ключом. Перед первым APK, подписанным постоянным ключом, старое приложение нужно удалить и установить новую версию заново.
- После перехода на постоянную подпись все будущие обновления смогут устанавливаться поверх приложения после подтверждения системного установщика.
- Файл JKS и пароль нужно сохранить в резервной копии. Потеря ключа сделает невозможным выпуск совместимых обновлений поверх уже установленной версии.
