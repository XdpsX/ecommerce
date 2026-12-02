import { FieldHelp } from './FieldHelp'

type FieldLabelProps = {
  htmlFor: string
  label: string
  required?: boolean
  help?: {
    ariaLabel: string
    text: string
    align?: 'start' | 'end'
  }
}

export function FieldLabel({
  htmlFor,
  label,
  required = false,
  help,
}: FieldLabelProps) {
  return (
    <div className="flex min-h-[1.125rem] items-center gap-1.5 text-[0.8125rem] font-medium text-foreground">
      <label
        htmlFor={htmlFor}
        className="inline min-w-0 flex-[0_1_auto] font-[inherit]"
      >
        {label}
      </label>
      {required && (
        <span
          className="text-[0.9375rem] leading-none font-bold text-destructive"
          aria-hidden="true"
        >
          *
        </span>
      )}
      {help && <FieldHelp {...help} />}
    </div>
  )
}
