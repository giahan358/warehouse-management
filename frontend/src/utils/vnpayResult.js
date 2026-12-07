// Read the exact transaction from the backend; never infer success from other invoices.
export async function resolveVnpayResult(result, paymentId, getPayment, delay = (ms) => new Promise((resolve) => setTimeout(resolve, ms))) {
  if (result !== 'pending' || !/^\d+$/.test(paymentId ?? '')) return result;
  for (let attempt = 0; attempt < 5; attempt += 1) {
    try {
      const payment = await getPayment(paymentId);
      if (payment.status === 'SUCCESS') return 'success';
      if (payment.status === 'FAILED') return 'failed';
    } catch {
      return 'pending';
    }
    if (attempt < 4) await delay(2000);
  }
  return 'pending';
}
