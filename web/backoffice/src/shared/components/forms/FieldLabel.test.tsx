import { FieldLabel } from './FieldLabel'
import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'

describe('FieldLabel', () => {
  it('associates the label, shows required state, and keeps help separate', async () => {
    const user = userEvent.setup()
    const submit = vi.fn()
    render(
      <form
        onSubmit={(event) => {
          event.preventDefault()
          submit()
        }}
      >
        <FieldLabel
          htmlFor="display-name"
          label="Display name"
          required
          help={{
            ariaLabel: 'Help for display name',
            text: 'Shown in the account menu.',
          }}
        />
        <input id="display-name" />
        <button type="submit">Save</button>
      </form>,
    )

    expect(screen.getByText('*')).toHaveAttribute('aria-hidden', 'true')
    await user.click(screen.getByText('Display name'))
    expect(screen.getByLabelText('Display name')).toHaveFocus()
    await user.click(
      screen.getByRole('button', { name: 'Help for display name' }),
    )
    expect(screen.getByRole('tooltip')).toHaveTextContent(
      'Shown in the account menu.',
    )
    expect(submit).not.toHaveBeenCalled()

    fireEvent.keyDown(
      screen.getByRole('button', { name: 'Help for display name' }),
      { key: 'Escape' },
    )
    expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
  })
})
