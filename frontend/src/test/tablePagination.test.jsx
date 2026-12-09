import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, expect, it, vi } from 'vitest';
import inboundApi from '../api/inboundApi';
import StaffCountingListPage from '../pages/inbound/StaffCountingListPage';

afterEach(() => { cleanup(); vi.restoreAllMocks(); });

it('shows 10 rows per page and lets staff reach the remaining records', async () => {
  vi.spyOn(inboundApi, 'getSchedule').mockResolvedValue(Array.from({ length: 23 }, (_, i) => ({
    id: `COUNT-${i + 1}`, receiptId: i + 1, status: 'RECEIVING', dock: 'D-01', customer: 'Khách hàng', skuCount: 1,
  })));
  render(<MemoryRouter><StaffCountingListPage /></MemoryRouter>);
  await screen.findByText('COUNT-1');
  expect(screen.getAllByText('Mở phiếu kiểm đếm')).toHaveLength(10);
  expect(screen.getAllByText('Mở phiếu kiểm đếm')[0].closest('button')).toBeEnabled();
  expect(screen.queryByText('COUNT-11')).not.toBeInTheDocument();
  fireEvent.click(screen.getByTitle('2'));
  await screen.findByText('COUNT-11');
  expect(screen.queryByText('COUNT-1')).not.toBeInTheDocument();
  expect(screen.getAllByText('Mở phiếu kiểm đếm')).toHaveLength(10);
  fireEvent.click(screen.getByTitle('3'));
  expect(await screen.findByText('COUNT-23')).toBeInTheDocument();
  expect(screen.getAllByText('Mở phiếu kiểm đếm')).toHaveLength(3);
  expect(screen.queryByText('COUNT-11')).not.toBeInTheDocument();
}, 30000);
