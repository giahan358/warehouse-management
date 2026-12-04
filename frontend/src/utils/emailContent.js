const invoiceStatusLabels = { UNPAID: 'Chưa thanh toán', PAID: 'Đã thanh toán', OVERDUE: 'Quá hạn', CANCELLED: 'Đã hủy' }

// Localize the status line of previously sent invoice emails without changing their stored content.
export function displayEmailContent(content) {
  return (content || '—').replace(/(^|\n)(Trạng thái:\s*)(UNPAID|PAID|OVERDUE|CANCELLED)(?=\s*(?:\r?\n|$))/g,
    (_, start, label, status) => start + label + invoiceStatusLabels[status])
}
