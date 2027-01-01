/** Elements that continue the line they are in. Every other one stands apart, such as a paragraph or a cell. */
const INLINE = new Set(['A', 'BUTTON', 'CODE', 'EM', 'SPAN', 'STRONG']);

/** The text of an element as a reader sees it. A space that is missing within a line is missing here, too. For tests. */
export function wordsOf(element: Element | null | undefined): string {
  return element ? textOf(element).replace(/\s+/g, ' ').trim() : '';
}

/** The text of every row of a table, cell by cell. Without the table, there is no row. For tests. */
export function cellsOf(table: Element | null): string[][] {
  return [...(table?.querySelectorAll('tr') ?? [])].map((row) => [...row.children].map(wordsOf));
}

function textOf(node: Node): string {
  if (!(node instanceof Element)) {
    return node.nodeType === Node.TEXT_NODE ? (node.textContent ?? '') : '';
  }
  const text = [...node.childNodes].map(textOf).join('');
  return INLINE.has(node.tagName) ? text : ` ${text} `;
}
