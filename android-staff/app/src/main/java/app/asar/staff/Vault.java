package app.asar.staff;

interface Vault {
  void put(String key, byte[] value) throws Exception;

  byte[] get(String key);

  void remove(String key);
}
