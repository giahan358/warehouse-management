import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import invoiceApi from '../../api/invoiceApi'
import InvoiceDetailDrawer from './InvoiceDetailDrawer'

afterEach(() => { cleanup(); vi.restoreAllMocks() })

it('shows company and tax information without the unused billing-address and rental-location rows', async () => {
  vi.spyOn(invoiceApi, 'getDetail').mockResolvedValue({
    customer: 'Doanh nghiệp thử', tax: '0123456789', address: '—', location: '—',
    items: [], subtotal: 5000000, vat: 400000, total: 5400000,
  })
  render(<InvoiceDetailDrawer open invoice={{ invoiceId: 42, id: 'INV-TEST', status: 'PAID', total: 5400000 }} onClose={vi.fn()} />)
  expect(await screen.findByText('Doanh nghiệp thử')).toBeInTheDocument()
  expect(screen.getByText('0123456789')).toBeInTheDocument()
  expect(screen.queryByText('Địa chỉ đăng ký cước:')).not.toBeInTheDocument()
  expect(screen.queryByText('Vị trí thuê:')).not.toBeInTheDocument()
})
