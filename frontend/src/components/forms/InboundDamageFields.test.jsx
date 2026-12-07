import { useState } from 'react'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it } from 'vitest'
import InboundDamageFields from './InboundDamageFields'

afterEach(cleanup)

it('shows damage types only for a positive damaged count and clears them when the count returns to zero', async () => {
  const user = userEvent.setup()
  function Form() {
    const [value, setValue] = useState({ damaged: 0, appearance: 'OK' })
    return <>
      <InboundDamageFields value={value} actual={99} sku="SKU-1"
        onChange={patch => setValue(current => ({ ...current, ...patch }))} />
      <output data-testid="value">{JSON.stringify(value)}</output>
    </>
  }
  render(<Form />)
  expect(screen.queryByRole('combobox')).not.toBeInTheDocument()
  const damaged = screen.getByRole('spinbutton', { name: 'Số hàng hư hỏng SKU-1' })
  fireEvent.change(damaged, { target: { value: '2' } })
  fireEvent.blur(damaged)
  await user.click(await screen.findByRole('combobox', { name: 'Tình trạng hư hỏng SKU-1' }))
  expect(screen.queryByText('Nguyên vẹn 100%')).not.toBeInTheDocument()
  await user.click(await screen.findByText('Móp bao bì'))
  expect(screen.getByTestId('value')).toHaveTextContent('"appearance":"DENTED"')
  fireEvent.change(damaged, { target: { value: '0' } })
  fireEvent.blur(damaged)
  expect(screen.queryByRole('combobox')).not.toBeInTheDocument()
  expect(screen.getByTestId('value')).toHaveTextContent('"appearance":"OK"')
})
