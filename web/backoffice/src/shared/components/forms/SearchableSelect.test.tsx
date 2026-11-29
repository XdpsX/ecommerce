import {
  SearchableSelect,
  type SearchableSelectOption,
} from './SearchableSelect'
import { act, cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { afterEach, describe, expect, it } from 'vitest'

const regions: SearchableSelectOption[] = [
  { value: 'east', label: 'Eastern region' },
  { value: 'west', label: 'Western region' },
]

afterEach(cleanup)

async function openSelect(
  user: ReturnType<typeof userEvent.setup>,
  trigger: HTMLElement,
) {
  trigger.focus()
  await user.keyboard('{ArrowDown}')
}

function SelectHarness({
  loading = false,
  errorMessage,
  portalContainer,
}: {
  loading?: boolean
  errorMessage?: string
  portalContainer?: HTMLElement | null
}) {
  const [value, setValue] = useState('east')
  const [query, setQuery] = useState('')
  const [open, setOpen] = useState(false)
  const options = query
    ? regions.filter((region) =>
        region.label.toLocaleLowerCase().includes(query.toLocaleLowerCase()),
      )
    : regions

  return (
    <SearchableSelect
      label="Region"
      placeholder="Select a region"
      searchLabel="Search regions"
      searchPlaceholder="Type a region"
      clearLabel="Clear region search"
      options={options}
      selectedOption={regions.find((region) => region.value === value)}
      inputValue={query}
      onInputValueChange={setQuery}
      onValueChange={(option) => setValue(option?.value ?? '')}
      open={open}
      onOpenChange={setOpen}
      portalContainer={portalContainer}
      loading={loading}
      loadingMessage={loading ? 'Searching regions' : undefined}
      errorMessage={errorMessage}
      emptyMessage="No matching regions"
      showEmpty={Boolean(query && !options.length)}
    />
  )
}

describe('SearchableSelect', () => {
  it('selects with pointer input, retains a filtered selection, and clears for another search', async () => {
    const user = userEvent.setup()
    render(<SelectHarness />)
    const trigger = screen.getByRole('combobox', { name: 'Region' })

    await openSelect(user, trigger)
    const input = screen.getByRole('combobox', { name: 'Search regions' })
    expect(input).toHaveFocus()
    await user.type(input, 'Western')
    expect(trigger).toHaveTextContent('Eastern region')
    await user.click(
      await screen.findByRole('option', { name: 'Western region' }),
    )
    expect(trigger).toHaveTextContent('Western region')

    await openSelect(user, trigger)
    const reopenedSearch = screen.getByRole('combobox', {
      name: 'Search regions',
    })
    await user.type(reopenedSearch, 'West')
    await user.click(
      screen.getByRole('button', { name: 'Clear region search' }),
    )
    expect(reopenedSearch).toHaveValue('')
    expect(screen.getAllByRole('option')).toHaveLength(2)
  })

  it('keeps existing options visible while loading and announces errors and empty results separately', async () => {
    const user = userEvent.setup()
    const { rerender } = render(<SelectHarness loading />)
    await openSelect(user, screen.getByRole('combobox', { name: 'Region' }))
    expect(screen.getByRole('option', { name: 'Eastern region' })).toBeVisible()
    expect(
      screen.getByRole('status', { name: 'Searching regions' }),
    ).toBeVisible()
    expect(screen.queryByText('No matching regions')).not.toBeInTheDocument()

    rerender(<SelectHarness errorMessage="Search unavailable" />)
    expect(screen.getByRole('alert')).toHaveTextContent('Search unavailable')
  })

  it('portals the popup inside the supplied native dialog', async () => {
    const user = userEvent.setup()
    const dialog = document.createElement('dialog')
    dialog.setAttribute('open', '')
    document.body.append(dialog)
    const { unmount, container } = render(
      <SelectHarness portalContainer={dialog} />,
    )

    await openSelect(
      user,
      within(container).getByRole('combobox', { name: 'Region' }),
    )
    expect(
      within(dialog).getByRole('combobox', { name: 'Search regions' }),
    ).toHaveFocus()
    expect(dialog.querySelector('[role="listbox"]')).toBeInTheDocument()

    unmount()
    act(() => dialog.remove())
  })
})
