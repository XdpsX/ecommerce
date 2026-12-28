# Customer carts

A cart belongs to one immutable Shop. Local guest intent is separate from the account cart in Ecommerce. See the [HTTP contract](../../contracts/openapi/storefront.yaml) and [Storefront session boundary](../../services/storefront-bff/README.md).

## Current facts and edits

Only the verified customer subject and Shop identify the root. Storefront scope and the appropriate cart permission are mandatory. A subject precondition catches cookie changes before writes. Management credentials do not authorize this API.

Reads, including anonymous quotes, evaluate up to 50 distinct SKU references at a time. Quantities range from 1 through 999. Only public, eligible lines show current catalog data. Available quantity excludes reservations and unverified Inventory. Prices are exact VND digit strings. A zero price is valid. The subtotal omits unavailable lines and includes insufficient-stock estimates. Opening the cart leaves observed price baselines intact. Adding or changing a quantity records the current eligible price for that line.

Absolute edits lock the scoped root and compare the expected version even for unchanged content. Missing carts read as version zero. A matching no-op keeps its version. After lost responses, read back and review before editing again.

## Guest recovery

The browser coordinates guest generations using a Web Lock and storage notifications. Each document is limited to 64 KiB within a 256 KiB namespace. Clearing site data also clears recovery state. Never persist account lines or bearer credentials in the browser.

On opening a Shop while authenticated, persist the guest generation, original quantities, expected account version, target subject and import UUID before sending. The root lock protects the merge and its immutable receipt in one transaction. Receipt lookup precedes version comparison. Exact replay returns the original resulting version even after later edits. A missing receipt alone cannot establish rollback. Keep the same payload and UUID after ambiguous failures, clear only the confirmed generation, then fetch the current cart separately. Never expire successful receipts independently of the recovery policy.

Duplicate quantities add. Limits reject the whole import. Review the two inputs and adjust guest quantities before a new attempt. Another subject cannot resume the frozen import. Guest intent for other Shops waits until opened.

Cart quotes and edits never reserve stock. [Customer checkout](ecommerce-order.md#customer-checkout) independently rechecks the whole cart, current prices and stock and consumes only the placed version.
