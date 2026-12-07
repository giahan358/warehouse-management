import { describe, expect, it, vi } from 'vitest';
import { resolveVnpayResult } from '../utils/vnpayResult';

describe('VNPay return while IPN is being processed', () => {
  it('shows success when the same pending transaction becomes successful', async () => {
    const read = vi.fn().mockResolvedValueOnce({ status: 'PENDING' }).mockResolvedValueOnce({ status: 'SUCCESS' });
    const wait = vi.fn().mockResolvedValue();
    expect(await resolveVnpayResult('pending', '7', read, wait)).toBe('success');
    expect(read).toHaveBeenNthCalledWith(2, '7');
    expect(wait).toHaveBeenCalledWith(2000);
  });
  it('does not invent success if the transaction stays pending', async () => {
    const read = vi.fn().mockResolvedValue({ status: 'PENDING' });
    expect(await resolveVnpayResult('pending', '7', read, vi.fn())).toBe('pending');
    expect(read).toHaveBeenCalledTimes(5);
  });
  it('handles a rejected transaction and failed lookup', async () => {
    expect(await resolveVnpayResult('pending', '7', vi.fn().mockResolvedValue({ status: 'FAILED' }))).toBe('failed');
    expect(await resolveVnpayResult('pending', '7', vi.fn().mockRejectedValue(new Error('offline')))).toBe('pending');
  });
  it('does not guess a transaction when an old return URL has no id', async () => {
    const read = vi.fn();
    expect(await resolveVnpayResult('pending', null, read)).toBe('pending');
    expect(read).not.toHaveBeenCalled();
  });
});
