const PAGE_RULE = "@page { size: landscape; margin: 8mm; }";

/**
 * Prints the previews only. It marks the page (`body.fp-printing`) and sets the page size for this print alone,
 * so the print rules never touch any other page of the app. Both are removed when printing ends.
 */
export function printPreview(): void {
  const style = document.createElement("style");
  style.id = "fp-print-page";
  style.textContent = PAGE_RULE;
  document.head.appendChild(style);
  document.body.classList.add("fp-printing");
  const done = () => {
    document.body.classList.remove("fp-printing");
    style.remove();
    window.removeEventListener("afterprint", done);
  };
  window.addEventListener("afterprint", done);
  window.print();
}
