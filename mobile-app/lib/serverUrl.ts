import AsyncStorage from '@react-native-async-storage/async-storage';
import Constants from 'expo-constants';

const STORAGE_KEY = 'serverUrl';

/**
 * During development the app is loaded from the computer that also runs Docker,
 * so the DMS is expected on port 80 of the same host.
 */
export function defaultServerUrl(): string {
  const host = Constants.expoConfig?.hostUri?.split(':')[0];
  return `http://${host || 'localhost'}`;
}

export async function getServerUrl(): Promise<string> {
  return (await AsyncStorage.getItem(STORAGE_KEY)) ?? defaultServerUrl();
}

/** Stores the address; an empty input restores the default. Returns false if it is not a valid address. */
export async function saveServerUrl(input: string): Promise<boolean> {
  const trimmed = input.trim().replace(/\/+$/, '');
  if (!trimmed) {
    await AsyncStorage.removeItem(STORAGE_KEY);
    return true;
  }
  const url = /^https?:\/\//i.test(trimmed) ? trimmed : `http://${trimmed}`;
  if (!/^https?:\/\/[^\s/:]+(:\d{1,5})?$/i.test(url)) {
    return false;
  }
  await AsyncStorage.setItem(STORAGE_KEY, url);
  return true;
}
