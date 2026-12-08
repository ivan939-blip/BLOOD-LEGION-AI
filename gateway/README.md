# Генератори BLOOD LEGION AI

На екрані студії є **Вибрати генератор** та **Перевірити ліміти**.

| Джерело | Робота в застосунку |
| --- | --- |
| Magic Hour · LTX-2.5 | Через окремий шлюз після налаштування або через сторінку Magic Hour у браузері |
| Wan 2.1 · Hugging Face | Через Gradio після підключення GPU |
| Wan 2.1 · Colab | Відкриває існуючий ноутбук у браузері |

Magic Hour Basic: 300 стартових кредитів. По 100 щодня можна забрати вручну до семи разів. Денний ліміт безреєстраційної сторінки окремий. Екран перевірки лімітів показує поточний баланс, коли налаштовано шлюз. Попередній тест 480p, 9:16, 3 секунди, LTX-2.5 витратив 72 кредити. Це довідкова оцінка, ціна провайдера може змінитися.

## Приватний шлюз для Magic Hour

`gateway/worker.mjs` призначений для окремого Cloudflare Worker. База Android задається в **Налаштування → Сервер Magic Hour**. Провайдерський ключ вводиться лише в секрети Cloudflare. Застосунку потрібні адреса Worker та окремий випадковий код доступу завдовжки від 32 символів.

```sh
npx wrangler secret put MAGIC_HOUR_API_KEY --config gateway/wrangler.toml
npx wrangler secret put BLOOD_LEGION_ACCESS_TOKEN --config gateway/wrangler.toml
npx wrangler deploy --config gateway/wrangler.toml
```

Шлюз перевіряє статус плану і баланс до генерації та відхиляє активне автопоповнення. Для загальнодоступної багатокористувацької версії потрібні окремі облікові записи й квоти. API Playground перевірено на стартових кредитах. Для Worker потрібен ключ Magic Hour, що має доступ до `/v1/account` і `/v1/text-to-video`.

- [Magic Hour: правила кредитів](https://help.magichour.ai/en/articles/12612555-understanding-credits)
- [Magic Hour: баланс і статус плану](https://docs.magichour.ai/api-reference/account/get-account-details)
