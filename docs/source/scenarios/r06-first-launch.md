# R06. Первый запуск и ежедневный ввод

**Среда.** 25 ноября 2026, 21:57–22:12 MSK (Europe/Moscow). Windows Android Emulator `emulator-5554`, Android 17 (API 37), 1080×2400, Android `en-US`, интерфейс приложения английский. `ru.innim.my_finance` из Google Play, `1.16.0+4249_gp` (код 4249). Данные установленного приложения были сброшены до прогона, на экране было приветствие. Вход в профиль не выполнялся. Денежные проверки шли за неделю 22–28 ноября 2026, суммы в RUB. [Вопросы перед постановкой задач](../implementation-questions.md)

<a id="r06-01"></a>
## R06-01. Первый запуск и первый счёт

1. `Welcome to Money manager!` → `Start` → `Choose your default currency`. При `en-US` изначально выбран USD. Нажатие `Next` без смены выбора привело на экран баланса с USD. Системная кнопка «Назад» вернула к валютам. В поиске ввели `RUB`, выбрали `Russian Rouble` и снова нажали `Next`. [Приветствие](../screenshots/investigation/r06/01-welcome.webp) · [Выбор валюты](../screenshots/investigation/r06/02-after-start.webp) · [Баланс в USD](../screenshots/investigation/r06/03-main-balance.webp) · [Выбор RUB](../screenshots/investigation/r06/04-rub-selected.webp)
2. На `Enter main account balance` есть сумма и код выбранной валюты, поля имени нет. Поле можно оставить на нуле. `Next` с нулём открыл предложение включить уведомления для напоминаний. `Later` сразу привело на главную, вход в профиль не потребовался. [Сумма первого счёта](../screenshots/investigation/r06/06-after-balance.webp) · [Запрос уведомлений](../screenshots/investigation/r06/07-after-next.webp)
3. На `Home` выбраны `Total`, `Expenses` и `Week`, общий остаток 0 RUB, подсказка `Start adding transactions to see the statistics`. В `Accounts` уже есть единственный счёт `Main` на 0 RUB, с зелёной иконкой купюр. По `+` на главной первый раз показались подсказки формы, затем `Add Transactions` с выбранным `Main`, расходом, датой `today` (25 ноября), суммой 0 на экране без фокуса и без выбранной категории. Теги, комментарий и фото пусты. [Пустая главная](../screenshots/investigation/r06/08-empty-home.webp) · [Счета](../screenshots/investigation/r06/20-initial-accounts.webp) · [Первая подсказка](../screenshots/investigation/r06/09-initial-expense.webp) · [Исходная форма](../screenshots/investigation/r06/12-expense-grid.webp)
4. После осмотра категорий (R06-02) сохранили расход 1 RUB, `Health`, `Main`, 25 ноября. Вернулись на `Home → Total`, расход недели 1 RUB, остаток −1 RUB. Нажатие строки `Health` открыло список с одной записью, нажатие записи — карточку с теми же полями. Затем запись удалили, остаток вернулся к 0 RUB. [Заполненная форма](../screenshots/investigation/r06/21-first-expense-form.webp) · [Главная после сохранения](../screenshots/investigation/r06/22-first-expense-home.webp) · [Карточка](../screenshots/investigation/r06/23-first-expense-card.webp)

Нулевого числа счетов в этом маршруте получить не удалось. Мастер создаёт `Main`, а при единственном счёте форма его редактирования показывает `Save` без `Delete`. Долгое нажатие на строку единственного счёта также не открыло меню архива. Поведение `+` при фактическом отсутствии счетов осталось непроверенным. [Низ формы единственного счёта](../screenshots/investigation/r06/85-last-account-edit.webp)

<a id="r06-02"></a>
## R06-02. Стартовые категории

Перед первым сохранением открыли `Menu → Categories`, обе вкладки `Add Transactions` и оба экрана `More`. Порядок ниже приведён по строкам слева направо. Кадры справочника фиксируют полный набор, включая цвета и иконки.

| Вкладка | Справочник и экран `More` | Сетка в форме |
| --- | --- | --- |
| `Expenses` | `Health`, `Leisure`, `Home`, `Cafe` / `Education`, `Gifts`, `Groceries`, `Family` / `Workout`, `Transportation`, `Other` | Первые 7 категорий в том же порядке, затем `More` |
| `Income` | `Paycheck`, `Gift`, `Interest`, `Other` | Все 4 категории, затем `More` на новой строке |

В новом расходе выбрали `Family` через `More`, переключились на доход и увидели сетку без выделения. Выбрали `Paycheck`, вернулись на расход и увидели сетку без выделения. При смене типа в правке ранее сохранённого расхода также понадобилось выбрать категорию нового типа. [Сетка расходов](../screenshots/investigation/r06/12-expense-grid.webp) · [More расходов](../screenshots/investigation/r06/13-expense-more.webp) · [Сетка доходов после переключения](../screenshots/investigation/r06/14-income-grid.webp) · [More доходов](../screenshots/investigation/r06/15-income-more.webp) · [Возврат к расходам](../screenshots/investigation/r06/16-return-to-expense.webp) · [Справочник расходов](../screenshots/investigation/r06/17-directory-expense.webp) · [Справочник доходов](../screenshots/investigation/r06/19-directory-income.webp)

<a id="r06-03"></a>
## R06-03. Предвыбор счёта и возврат на главную

Добавили `FT-R06-A` с 10 RUB и `FT-R06-B` со 100 RUB через `Accounts → +`. Счёт `Main` остался на 0 RUB. Под «выбранным счётом» ниже имеется в виду выбор через стрелку в заголовке главной. В настройках `Personalization → Add Transactions → Default account` исходно было `Not selected`. [Счета перед проверкой](../screenshots/investigation/r06/25-test-accounts.webp)

| Откуда открыли `+` | Счёт в форме | Остальные поля |
| --- | --- | --- |
| `Home → Total`, счёт по умолчанию не задан | `Not selected` | `Expenses`, категория не выбрана, `today`, сумма не введена |
| `Home → B`, счёт по умолчанию не задан | B | Те же |
| `Home → B`, в настройках выбран A | B | Те же |
| `Home → Total`, в настройках выбран A | A | Те же |

После перехода из настроек на главной вновь отображался `Total`. Для проверки с выбранным B и настроенным A счёт B выбрали заново. При выбранном B карандаш рядом с остатком открывает диалог `Edit Balance` с текущей суммой 100 RUB и кнопками `Cancel` и `Edit`. Значок списка справа в шапке открывает `Transactions`. [Из Total без счёта по умолчанию](../screenshots/investigation/r06/26-from-total.webp) · [Из B](../screenshots/investigation/r06/28-from-b.webp) · [Из B при настроенном A](../screenshots/investigation/r06/31-from-b-default-a.webp) · [Из Total при настроенном A](../screenshots/investigation/r06/36-reopened-after-discard.webp) · [Карандаш](../screenshots/investigation/r06/30-home-pencil.webp) · [Список](../screenshots/investigation/r06/27-home-action.webp)

После ввода 47 RUB, категории и даты «вчера» системная кнопка «Назад» при скрытой клавиатуре открыла `Transaction was changed → Exit without saving?`. `No` оставил поля в форме. `Yes` закрыл форму и вернул исходный экран. Из `Total` вернулись в `Total` с остатком 110 RUB, следующее открытие показало пустую сумму, дату сегодня и счёт A. При повторе из B вернулись на `Home → B` со 100 RUB и пустой неделей. Затем сохранили расход из R06-05 через `Add`, вернулись на `Home → B` с 80 RUB и расходом 20 RUB. [Диалог](../screenshots/investigation/r06/33-exit-draft.webp) · [После No](../screenshots/investigation/r06/34-retained-draft.webp) · [Возврат после Yes из B](../screenshots/investigation/r06/35-discard-return.webp) · [Возврат после сохранения](../screenshots/investigation/r06/39-saved-return.webp)

<a id="r06-04"></a>
## R06-04. Суммы и калькулятор

Новый расход `Health` за 25 ноября, счёт A с 10 RUB. Успешные расходы удаляли перед следующей пробой. В Android-клавиатуре видны минус, запятая и точка. В `Settings → Advanced customization → Decimal separator` есть `Default` (в этой локали пример `0.1`), `Period` и `Comma`. [Клавиатура](../screenshots/investigation/r06/89-minus-keyboard.webp) · [Варианты разделителя](../screenshots/investigation/r06/58-separator-options.webp)

| Ввод | Что видно в форме | После `Add` |
| --- | --- | --- |
| `0`, режим `Comma` | Клавиатура ввела 0. | `Invalid amount entered`, новых строк 0, остаток 10 RUB. [Ввод](../screenshots/investigation/r06/60-zero-input.webp) · [Ошибка](../screenshots/investigation/r06/61-zero-save.webp) |
| `−1`, режим `Comma`, повтор при `Default` | Минус не появился в поле, осталась цифра 1. Повтор проверен при чистом остатке 10 RUB. | Сохранился положительный расход 1 RUB, одна строка, остаток 9 RUB в повторе. [Поле](../screenshots/investigation/r06/90-minus-retest.webp) · [Остаток](../screenshots/investigation/r06/64-minus-result.webp) · [История](../screenshots/investigation/r06/67-minus-history.webp) |
| `10,25`, режим `Comma` | В поле `10,25`. | Списалось 10,25 RUB, одна строка, остаток −0,25 RUB. [Поле](../screenshots/investigation/r06/69-comma-ready.webp) · [Остаток](../screenshots/investigation/r06/70-negative-balance.webp) · [История](../screenshots/investigation/r06/71-fraction-history.webp) |
| `10,251`, режим `Comma` | Третья дробная цифра появилась в поле. | `Invalid amount entered`, новых строк 0, остаток 10 RUB. [Ошибка](../screenshots/investigation/r06/74-extra-precision-save.webp) |
| `10.25`, режим `Comma` | В поле осталась точка. | Списалось 10,25 RUB, одна строка, остаток −0,25 RUB. Отображение с запятой. [Поле](../screenshots/investigation/r06/72-period-in-comma.webp) · [Остаток](../screenshots/investigation/r06/75-period-in-comma-result.webp) |
| `2,5` и `2.5`, режим `Period`, отдельные сохранения | Оба варианта ввода дошли до сохранения. | Каждый раз одна строка на 2,50 RUB, A с 10 до 7,50 RUB, общий остаток со 150 до 147,50 RUB. На экране дробь с точкой. [Запятая в форме](../screenshots/investigation/r06/79-comma-in-period.webp) · [После ввода запятой](../screenshots/investigation/r06/80-comma-in-period-result.webp) · [После ввода точки](../screenshots/investigation/r06/81-period-in-period-result.webp) |

Калькулятор открывается значком рядом с валютой. Ввели `2 + 3`, нажали `=`, получили 5. На месте `=` появилась кнопка подтверждения. Ею вернули 5 в поле суммы той же формы на A. Списание после калькулятора не проводили, форму закрыли с отменой. [Расчёт](../screenshots/investigation/r06/77-calculator-result.webp) · [Результат в форме](../screenshots/investigation/r06/78-calculator-in-form.webp)

<a id="r06-05"></a>
## R06-05. Смена категории, типа и копирование

1. На B (100 RUB) сохранили один расход 20 RUB, `Health`, 24 ноября (вчера), комментарий `FT-R06-copy`. Итог B 80 RUB. `Home → Transactions → Expenses → строка → карандаш` открыл `Edit Transaction`. Выбрали `Leisure`, нажали `Save`. Вернулись в карточку с новой категорией, прежней суммой, счётом, датой и комментарием. [Форма нового расхода](../screenshots/investigation/r06/38-expense-20.webp) · [Остаток 80 RUB](../screenshots/investigation/r06/39-saved-return.webp) · [Категория после правки](../screenshots/investigation/r06/41-edited-category.webp)
2. Снова открыли правку, нажали `Income`. Сумма, дата, счёт и комментарий сохранились в форме. Выбрали `Paycheck` из сетки доходов и нажали `Save`. После возврата из карточки список остался на вкладке `Expenses` с 0 строк. На вкладке `Income` одна строка 20 RUB за 24 ноября. Остаток B стал 120 RUB. [Правка при смене вкладки](../screenshots/investigation/r06/42-edit-income-before-selection.webp) · [Карточка дохода](../screenshots/investigation/r06/44-converted-card.webp) · [Расходы](../screenshots/investigation/r06/45-expenses-after-conversion.webp) · [Доходы](../screenshots/investigation/r06/46-income-after-conversion.webp) · [Остаток 120 RUB](../screenshots/investigation/r06/47-b-120.webp)
3. В карточке дохода нажали `Copy`. Открылась `Add Transactions → Income` с исходными B, 20 RUB, `Paycheck`, вчерашней датой 24 ноября и комментарием. Теги и фото в исходнике были пусты. Системная кнопка «Назад» → `Yes` в диалоге отмены вернула карточку. В доходах осталась одна строка на 20 RUB. Повторили `Copy → Add`. Форма закрылась в список на `Income`. Там появились две строки по 20 RUB под одной датой 24 ноября. [Предзаполнение](../screenshots/investigation/r06/48-copy-form.webp) · [Отмена](../screenshots/investigation/r06/49-copy-cancel.webp) · [Одна строка после отмены](../screenshots/investigation/r06/51-one-row-after-cancel.webp) · [Две строки после Add](../screenshots/investigation/r06/52-copy-saved-return.webp)
4. Принудительно остановили приложение средствами Android и снова запустили. `Home` открылся на `Total` со 150 RUB. `Transactions → Income` показал две строки на 40 RUB, обе карточки открылись с теми же полями. В `Accounts` у B было 140 RUB, у A — 10 RUB, у `Main` — 0 RUB. [Главная после запуска](../screenshots/investigation/r06/53-relaunch-home.webp) · [Список](../screenshots/investigation/r06/54-relaunch-history.webp) · [Первая карточка](../screenshots/investigation/r06/55-relaunch-first-card.webp) · [Вторая карточка](../screenshots/investigation/r06/56-relaunch-second-card.webp) · [Остатки](../screenshots/investigation/r06/57-relaunch-balances.webp)

## Состояние после прогона

Счета `FT-R06-A` и `FT-R06-B` удалены со всеми связанными тестовыми записями и без перевода остатка. Первый расход на `Main` удалён отдельно. Восстановлены `Default account → Not selected` и `Decimal separator → Default`. В истории расходов и доходов за неделю 22–28 ноября по 0 строк, остался `Main` на 0 RUB. Эмулятор оставлен на `Home → Total` после завершённого первого запуска. [Настройки счёта](../screenshots/investigation/r06/82-restored-default-account.webp) · [Разделитель](../screenshots/investigation/r06/83-restored-decimal-separator.webp) · [Счета](../screenshots/investigation/r06/84-restored-accounts.webp) · [Главная](../screenshots/investigation/r06/86-restored-home.webp) · [История расходов](../screenshots/investigation/r06/87-restored-expenses.webp) · [История доходов](../screenshots/investigation/r06/88-restored-income.webp)
