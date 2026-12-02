import { screen } from '@testing-library/react'
import type userEvent from '@testing-library/user-event'

export async function selectFieldOption(
  user: ReturnType<typeof userEvent.setup>,
  control: HTMLElement,
  label: string,
) {
  await user.click(control)
  await user.click(await screen.findByRole('option', { name: label }))
}
