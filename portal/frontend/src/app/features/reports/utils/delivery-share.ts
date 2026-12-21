/**
 * A share of the planned load in percent. While anything is missing it is rounded down to two decimals, so that
 * 269,999 of 270,000 shows 99.99% and never claims the whole target.
 */
export function deliveryShare(part: number, total: number): number | null {
  if (total <= 0) {
    return null;
  }
  const percent = (part / total) * 100;
  return part < total ? Math.floor(percent * 100) / 100 : percent;
}
