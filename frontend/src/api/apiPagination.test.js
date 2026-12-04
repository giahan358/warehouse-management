import { afterEach, expect, it, vi } from 'vitest';
import portalClient from './axiosClient';
import userApi from './userApi';
import { customerApi } from './customerPortalApi';

// Exercise the HTTP pagination contract regardless of local/CI demo mode.
vi.mock('./axiosClient', async (importOriginal) => {
  const actual = await importOriginal();
  return { ...actual, USE_MOCK: false };
});

afterEach(() => vi.restoreAllMocks());

it('loads records beyond the first 100 for locally paginated lists', async () => {
  const get = vi.spyOn(portalClient, 'get').mockImplementation(async (_url, { params }) => ({
    data: { data: {
      content: Array.from({ length: params.page === 0 ? 100 : 3 }, (_, i) => ({ id: params.page * 100 + i + 1 })),
      page: params.page, totalPages: 2, totalElements: 103,
    } },
  }));
  const rows = await userApi.getAll({ page: 0, size: 100, keyword: 'test' });
  expect(rows).toHaveLength(103);
  expect(rows[102].id).toBe(103);
  expect(get).toHaveBeenLastCalledWith('/users', { params: { page: 1, size: 100, keyword: 'test' } });
});

it('retains customer pagination totals when envelope metadata is empty', async () => {
  vi.spyOn(portalClient, 'get').mockResolvedValue({ data: {
    success: true, meta: {}, data: {
      content: [{ id: 21 }], page: 2, size: 10, totalElements: 23, totalPages: 3,
    },
  } });
  const result = await customerApi.inbound.getList({ page: 2, size: 10 });
  expect(result.meta).toMatchObject({ page: 2, size: 10, totalElements: 23, totalPages: 3 });
});
