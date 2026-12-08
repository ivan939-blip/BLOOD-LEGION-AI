---
title: BLOOD LEGION AI
emoji: 🌑
colorFrom: red
colorTo: gray
sdk: gradio
sdk_version: 5.49.1
python_version: "3.11"
app_file: app.py
pinned: false
---

# BLOOD LEGION AI

Україномовна хмарна студія для генерації відео з тексту. Wan 2.1 T2V 1.3B, MP4, 16 кадрів/с. Доступні 832×480 та 480×832, приблизно 2 або 4 секунди.

## Hugging Face Spaces

Під час перевірки 7 грудня 2026 року форма створення Space для `ivan939-blip` вимагала PRO для Gradio. Розгортання можливе, коли в акаунті стане доступним створення Gradio Space з безкоштовним ZeroGPU. Розгорнутий Gradio API ще не перевірено.

Створи окремий Gradio Space, перенеси README.md, app.py та requirements.txt у корінь і вибери **ZeroGPU**. Перший запуск завантажує модель. Обчислення відбуваються на Hugging Face. ZeroGPU має чергу та квоту. Готові файли тимчасові, тому завантажуй їх після генерації.

## HTTP API для Android

1. На HTTPS-домені застосунку Space виконай POST `/gradio_api/call/generate`. Передай JSON `{"data":["A slow camera move through a gothic castle under a red moon","16:9","2 с"]}` з `Content-Type: application/json`.
2. Візьми `event_id` з відповіді й відкрий GET `/gradio_api/call/generate/<event_id>` як SSE. Залиш з’єднання відкритим до фінального `complete` або `error`.
3. У події `complete` прочитай URL MP4 з об’єкта відео (перший елемент масиву, поле `video.url`). Завантаж файл із того самого HTTPS-домену. Для Space з обмеженим доступом потрібна авторизація Hugging Face. Токен власника не слід вбудовувати в APK.

## Тест моделі на безкоштовному GPU

7 грудня 2026 року Wan 2.1 T2V 1.3B згенерувала MP4 у Google Colab на Tesla T4 з 8-бітним текстовим енкодером. Перевірено 832×480, 16 кадрів/с, 33 кадри та відкриття у браузерному програвачі. Код тесту міститься в `BLOOD-LEGION-480p-Colab.ipynb`.

## Kaggle

Якщо Colab не виділяє GPU, імпортуй [ноутбук Kaggle](BLOOD-LEGION-480p-Kaggle.ipynb) як приватний Notebook. У **Session options** вибери **GPU T4 x2** та увімкни **Internet**. Зміни опис сцени й натисни **Run All**. Готовий файл можна завантажити через **Output → /kaggle/working/**.

8 грудня 2026 року тест на Kaggle з Tesla T4 видав MP4 H.264, 832×480, 16 кадрів/с, 33 кадри (2,06 с). Рендер займав приблизно 6 хвилин без урахування завантаження моделі та експорту.

## Перевірка після розгортання

Запусти короткий приклад через API, завантаж результат і перевір в Android-програвачі. Для 16:9 очікується MP4 832×480, 16 кадрів/с. Після першого тесту перевір той самий сценарій через Gradio.

## Android

Клієнт у каталозі `android/`. GitHub Actions збирає debug APK із назвою артефакта `BLOOD-LEGION-AI-Android`. Кнопка Colab відкриває наявний ноутбук у браузері. Після запуску Gradio у налаштуваннях можна ввімкнути прямий шлях через HTTPS-домен проєкту. Клієнт перевіряє контракт API перед запитом і зберігає MP4 у Downloads.

Див. [генератори та ліміти](gateway/README.md).
