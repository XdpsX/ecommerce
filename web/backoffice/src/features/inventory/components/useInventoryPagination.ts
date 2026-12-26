import { useTranslation } from 'react-i18next'

export function useInventoryPagination(
  label: string,
  page: number,
  data: { totalPages: number; totalElements: number } | undefined,
  onPageChange: (page: number) => void,
  size = 20,
) {
  const { t } = useTranslation('inventory')

  return {
    pageIndex: page,
    pageSize: size,
    pageCount: data?.totalPages ?? 0,
    onPageChange,
    label,
    summary: t('summary', {
      page: page + 1,
      pages: data?.totalPages,
      total: data?.totalElements,
    }),
    previousLabel: t('previous'),
    nextLabel: t('next'),
  }
}
