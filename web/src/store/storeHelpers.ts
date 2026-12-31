import { activeFixedBillsOf } from '../domain/budget';
import { setCustomCategoriesSnapshot } from '../domain/categories';
import type { CustomCategory } from '../domain/models';

export { activeFixedBillsOf };

export function setCustomCategoriesOrEmpty(cats: CustomCategory[]): void {
  setCustomCategoriesSnapshot(cats);
}

export function advanceFixedTransactionId(ym: { year: number; month: number }, billId: string): string {
  const mm = String(ym.month).padStart(2, '0');
  return `adv-fixed-${ym.year}-${mm}--${billId}`;
}
