# Privacy Policy — Minimalist Expenses

**Last updated:** December 2026

Minimalist Expenses (`com.minimalist.expenses`) is an offline-first personal finance app built so that your financial data stays exclusively on your device.

## Data Collection & Sharing

- **No personal or financial data is collected** by the developer.
- **No SMS messages, merchant names, amounts, or account balances ever leave your device.**
- **No ads, analytics SDKs, or third-party trackers** are included in the app.

## Permissions Used

| Permission | Purpose |
| :--- | :--- |
| **Read / Receive SMS (`READ_SMS`, `RECEIVE_SMS`)** | Core feature: scans bank/transaction alerts locally on-device to record expenses and income automatically. Non-transactional personal messages are ignored and never uploaded or stored externally. |
| **Internet** *(optional)* | Used only if you explicitly choose to download the optional on-device AI model file. No transaction or SMS data is ever transmitted. |

## Local Storage & Security

- All transactions, categories, budgets, and settings are stored in a local SQLite (Room) database on your device.
- Backups are exported locally only when you initiate an export.

## Data Deletion

Because there are no developer servers storing your data, uninstalling the app or clearing app storage in Android Settings permanently deletes all recorded transactions and preferences.

## Contact

For questions or privacy concerns, please open an issue in this repository.
