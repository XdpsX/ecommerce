import { SearchInput } from './SearchInput'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createRef } from 'react'
import { describe, expect, it, vi } from 'vitest'

describe('SearchInput', () => {
  it('forwards its input ref and preserves native keyboard and input behavior', async () => {
    const user = userEvent.setup()
    const ref = createRef<HTMLInputElement>()
    const onChange = vi.fn()
    const onKeyDown = vi.fn()
    render(
      <SearchInput
        ref={ref}
        aria-label="Search customers"
        placeholder="Name or email"
        value=""
        onChange={onChange}
        onKeyDown={onKeyDown}
      />,
    )
    const input = screen.getByRole('textbox', { name: 'Search customers' })

    expect(ref.current).toBe(input)
    expect(input).toHaveAttribute('placeholder', 'Name or email')
    await user.type(input, 'riley{Enter}')
    expect(onChange).toHaveBeenCalled()
    expect(onKeyDown).toHaveBeenCalledWith(
      expect.objectContaining({ key: 'Enter' }),
    )
    expect(input.parentElement?.querySelector('svg')).toBeInTheDocument()
  })
})
