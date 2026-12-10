const TokenKey = 'Admin-Token:' + import.meta.env.VITE_APP_CONTEXT_PATH;

const tokenStorage = useStorage<null | string>(TokenKey, null);

export const getToken = () => tokenStorage.value;

export const setToken = (access_token: string) => (tokenStorage.value = access_token);

export const removeToken = () => (tokenStorage.value = null);
