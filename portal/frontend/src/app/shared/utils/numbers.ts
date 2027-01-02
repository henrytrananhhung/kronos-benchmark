/** "1,234.5": numbers in sentences look like those of the number pipe in templates. */
export function decimal(value: number, mostDigits = 3): string {
  return value.toLocaleString('en-US', { maximumFractionDigits: mostDigits });
}

/** "1,235" */
export function whole(value: number): string {
  return decimal(value, 0);
}

/** "1 value" or "1,200 values" */
export function count(value: number, one: string, many: string): string {
  return `${whole(value)} ${value === 1 ? one : many}`;
}
