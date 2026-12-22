import { Search } from 'lucide-react'
import { type ComponentPropsWithoutRef, forwardRef } from 'react'

type SearchInputProps = ComponentPropsWithoutRef<'input'> & {
  wrapperClassName?: string
}

export const SearchInput = forwardRef<HTMLInputElement, SearchInputProps>(
  function SearchInput({ className, wrapperClassName, ...inputProps }, ref) {
    return (
      <span
        className={`relative block min-w-0 ${wrapperClassName ?? ''}`.trim()}
      >
        <Search
          aria-hidden="true"
          className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground"
        />
        <input
          {...inputProps}
          ref={ref}
          className={`search-input-control min-h-10 w-full rounded-md border border-input bg-background py-2 pr-2.5 pl-9 font-[inherit] text-[0.8125rem] text-foreground ${className ?? ''}`.trim()}
        />
      </span>
    )
  },
)
