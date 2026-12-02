import { Combobox } from '@base-ui/react/combobox'
import { Check, ChevronDown, LoaderCircle, Search, X } from 'lucide-react'
import { type ReactNode, type Ref, type RefObject, useRef } from 'react'

export type SearchableSelectOption = {
  value: string
  label: string
}

type SearchableSelectProps = {
  label: string
  placeholder: string
  searchLabel: string
  searchPlaceholder: string
  clearLabel: string
  options: SearchableSelectOption[]
  selectedOption: SearchableSelectOption | undefined
  inputValue: string
  onInputValueChange: (value: string) => void
  onValueChange: (option: SearchableSelectOption | null) => void
  open: boolean
  onOpenChange: (open: boolean) => void
  triggerRef?: Ref<HTMLButtonElement> | undefined
  portalContainer?:
    | HTMLElement
    | ShadowRoot
    | RefObject<HTMLElement | ShadowRoot | null>
    | null
    | undefined
  disabled?: boolean | undefined
  invalid?: boolean | undefined
  describedBy?: string | undefined
  loading?: boolean | undefined
  loadingMessage?: string | undefined
  errorMessage?: string | undefined
  emptyMessage?: string | undefined
  showEmpty?: boolean | undefined
  footer?: ReactNode
}

export function SearchableSelect({
  label,
  placeholder,
  searchLabel,
  searchPlaceholder,
  clearLabel,
  options,
  selectedOption,
  inputValue,
  onInputValueChange,
  onValueChange,
  open,
  onOpenChange,
  triggerRef,
  portalContainer,
  disabled = false,
  invalid = false,
  describedBy,
  loading = false,
  loadingMessage,
  errorMessage,
  emptyMessage,
  showEmpty = false,
  footer,
}: SearchableSelectProps) {
  const inputRef = useRef<HTMLInputElement>(null)

  return (
    <Combobox.Root
      items={options}
      filter={null}
      modal={false}
      open={open}
      onOpenChange={onOpenChange}
      value={selectedOption ?? null}
      inputValue={inputValue}
      itemToStringLabel={(option) => option.label}
      itemToStringValue={(option) => option.value}
      onInputValueChange={onInputValueChange}
      onValueChange={(option) => {
        onValueChange(option)
        onOpenChange(false)
      }}
      autoHighlight
      disabled={disabled}
    >
      <Combobox.Label className="text-sm font-medium">{label}</Combobox.Label>
      <Combobox.Trigger
        ref={triggerRef}
        className="flex min-h-10 w-full min-w-0 items-center justify-between gap-3 rounded-md border border-input bg-background py-2 pr-3 pl-3 text-left text-foreground disabled:cursor-not-allowed disabled:border-border disabled:bg-muted disabled:text-muted-foreground disabled:opacity-100 aria-invalid:border-destructive"
        aria-invalid={invalid}
        aria-describedby={describedBy}
      >
        <span className="min-w-0 flex-1 overflow-hidden text-ellipsis whitespace-nowrap">
          <Combobox.Value placeholder={placeholder} />
        </span>
        <ChevronDown aria-hidden="true" className="size-4 shrink-0" />
      </Combobox.Trigger>
      <Combobox.Portal container={portalContainer ?? undefined}>
        <Combobox.Positioner
          side="bottom"
          sideOffset={4}
          align="start"
          className="z-10 max-h-[min(20rem,var(--available-height))] w-[var(--anchor-width)]"
        >
          <Combobox.Popup
            className="flex max-h-[min(20rem,var(--available-height))] flex-col overflow-hidden rounded-md border border-border bg-popover text-popover-foreground shadow-[0_0.75rem_2rem_rgb(24_34_31_/_16%)]"
            initialFocus={inputRef}
          >
            <div className="mx-3 mt-2.5 mb-1.5 flex min-h-[2.875rem] min-w-0 shrink-0 items-center gap-2 rounded-md border border-input bg-background px-3 transition-[border-color,box-shadow] duration-150 focus-within:border-ring focus-within:shadow-[inset_0_0_0_1px_var(--ring)] [&>svg]:size-4 [&>svg]:shrink-0 [&>svg]:text-muted-foreground">
              <Search aria-hidden="true" />
              <Combobox.Input
                ref={inputRef}
                className="min-h-10 w-auto min-w-0 flex-1 rounded-none border-0 bg-transparent px-0 py-2 focus-visible:border-transparent focus-visible:ring-0 focus-visible:outline-none"
                type="text"
                aria-label={searchLabel}
                placeholder={searchPlaceholder}
              />
              {loading ? (
                <LoaderCircle
                  aria-label={loadingMessage}
                  className="size-4 shrink-0 animate-[spin_900ms_linear_infinite] text-muted-foreground"
                  role="status"
                />
              ) : inputValue ? (
                <button
                  type="button"
                  className="grid size-4 shrink-0 cursor-pointer place-items-center border-0 bg-transparent p-0 text-muted-foreground [&_svg]:size-4"
                  aria-label={clearLabel}
                  onMouseDown={(event) => event.preventDefault()}
                  onClick={() => onInputValueChange('')}
                >
                  <X aria-hidden="true" />
                </button>
              ) : null}
            </div>
            <Combobox.List className="grid min-h-0 flex-1 gap-0.5 overflow-y-auto overscroll-contain border-t border-border p-1.5">
              {options.map((option) => (
                <Combobox.Item
                  key={option.value}
                  value={option}
                  className="flex min-h-11 cursor-pointer items-center justify-between gap-3 overflow-hidden rounded-sm px-3 py-2 text-ellipsis whitespace-nowrap data-[highlighted]:bg-accent data-[highlighted]:text-accent-foreground data-[highlighted]:outline-none data-[selected]:bg-[color-mix(in_srgb,var(--primary)_9%,var(--background))] data-[selected]:font-semibold data-[highlighted]:data-[selected]:bg-accent data-[highlighted]:data-[selected]:text-accent-foreground data-[selected]:[&>svg]:opacity-100 data-[highlighted]:data-[selected]:[&>svg]:text-current"
                >
                  <span className="min-w-0 overflow-hidden text-ellipsis">
                    {option.label}
                  </span>
                  <Check
                    aria-hidden="true"
                    className="size-4 shrink-0 text-primary opacity-0"
                  />
                </Combobox.Item>
              ))}
            </Combobox.List>
            {errorMessage && (
              <div
                className="px-3 py-4 text-sm text-muted-foreground"
                role="alert"
              >
                {errorMessage}
              </div>
            )}
            {showEmpty && emptyMessage && !loading && !errorMessage && (
              <div
                className="px-3 py-4 text-sm text-muted-foreground"
                role="status"
              >
                {emptyMessage}
              </div>
            )}
            {footer && (
              <div className="shrink-0 border-t border-border p-2">
                {footer}
              </div>
            )}
          </Combobox.Popup>
        </Combobox.Positioner>
      </Combobox.Portal>
    </Combobox.Root>
  )
}
