package app.asar.staff;

import java.util.*;
import org.json.*;

final class AreaDiscovery {
  static JSONArray merge(JSONArray... sources) throws JSONException {
    Map<String, JSONObject> trips = new LinkedHashMap<>();
    for (JSONArray source : sources)
      for (int i = 0; i < source.length(); i++) {
        JSONObject trip = source.getJSONObject(i);
        String id = trip.getString("id");
        JSONObject existing = trips.get(id);
        if (existing == null) {
          existing = new JSONObject(trip.toString());
          existing.put("areas", new JSONArray());
          trips.put(id, existing);
        }
        Set<String> seen = new HashSet<>();
        JSONArray areas = existing.getJSONArray("areas");
        for (int j = 0; j < areas.length(); j++) seen.add(areas.getJSONObject(j).getString("id"));
        JSONArray added = trip.optJSONArray("areas");
        if (added != null)
          for (int j = 0; j < added.length(); j++)
            if (seen.add(added.getJSONObject(j).getString("id")))
              areas.put(new JSONObject(added.getJSONObject(j).toString()));
      }
    JSONArray result = new JSONArray();
    for (JSONObject trip : trips.values()) result.put(trip);
    return result;
  }
}
