// Authoritative Server Catalog (Never trust client for prices, rewards, or ownership)

export const SERVER_SHOP_ITEMS = {
  item_chai: { category: 'CONSUMABLE', price: 20, heal: 25 },
  item_samosa: { category: 'CONSUMABLE', price: 35, heal: 40 },
  item_masala_thali: { category: 'CONSUMABLE', price: 75, heal: 80 },
  outfit_kurta_saffron: { category: 'OUTFIT', price: 0 },
  outfit_indigo_jacket: { category: 'OUTFIT', price: 220 },
  outfit_royal_sherwani: { category: 'OUTFIT', price: 480 },
  outfit_street_kurti: { category: 'OUTFIT', price: 240 },
  outfit_neon_racer: { category: 'OUTFIT', price: 420 },
  acc_none: { category: 'ACCESSORY', price: 0 },
  acc_sunglasses: { category: 'ACCESSORY', price: 150 },
  acc_saffron_turban: { category: 'ACCESSORY', price: 280 },
  acc_royal_crown: { category: 'ACCESSORY', price: 650 }
};

export const SERVER_VEHICLES = {
  veh_auto_starter: { type: 'AUTO_RICKSHAW', price: 0, color: 0xFF16A34A },
  veh_scooter_city: { type: 'SCOOTER', price: 450, color: 0xFF38BDF8 },
  veh_bike_raftar: { type: 'BIKE', price: 900, color: 0xFFEF4444 },
  veh_sedan_maharaja: { type: 'CAR', price: 1650, color: 0xFFF8FAFC },
  veh_jeep_himalaya: { type: 'JEEP', price: 2400, color: 0xFF1E293B }
};

export const SERVER_MISSIONS = {
  m01_rajpath_tour: { coins: 180, xp: 100 },
  m02_chai_express: { coins: 220, xp: 120 },
  m03_bazaar_groceries: { coins: 240, xp: 130 },
  m04_masti_dance: { coins: 260, xp: 140 },
  m05_raftar_trial: { coins: 350, xp: 180 },
  m06_akhaada_sparring: { coins: 300, xp: 160 },
  m07_parkour_summit: { coins: 380, xp: 200 },
  m08_riverfront_cruise: { coins: 420, xp: 220 },
  m09_spice_express: { coins: 340, xp: 175 },
  m10_junction_shuttle: { coins: 360, xp: 190 },
  m11_hospital_emergency: { coins: 400, xp: 210 },
  m12_nalanda_quiz: { coins: 320, xp: 170 },
  m13_cricket_super_over: { coins: 380, xp: 200 },
  m14_football_cup: { coins: 400, xp: 210 },
  m15_duel_champion: { coins: 500, xp: 260 }
};

export function missionRewardFor(missionId, completedCount) {
  const def = SERVER_MISSIONS[missionId] || { coins: 180, xp: 100 };
  const isRepeat = Number(completedCount || 0) > 0;
  return {
    coins: isRepeat ? Math.max(40, Math.floor(def.coins * 0.4)) : def.coins,
    xp: isRepeat ? Math.max(25, Math.floor(def.xp * 0.4)) : def.xp
  };
}

export function xpRequiredForLevel(level) {
  return 100 + (Math.max(1, level) - 1) * 75;
}

export function applyServerXpAndCoins(profile, addCoins, addXp) {
  let xp = Math.max(0, Number(profile.xp || 0)) + Math.max(0, Number(addXp || 0));
  let level = Math.max(1, Number(profile.level || 1));
  while (xp >= xpRequiredForLevel(level)) {
    xp -= xpRequiredForLevel(level);
    level++;
  }
  const maxHealth = 100 + (level - 1) * 10;
  const coins = Math.max(0, Number(profile.coins || 0) + Number(addCoins || 0));
  return {
    level,
    xp,
    coins,
    maxHealth,
    health: Math.min(maxHealth, Number(profile.health || maxHealth))
  };
}
