package com.rae.crowns.init.misc;

import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.world.item.Item;

import static com.rae.crowns.CROWNS.REGISTRATE;

public class ItemInit {

    //to do list -> uranium ore (enrichment ?) + plutonium (created from 235) + depletion of fuel
    public static final ItemEntry<Item>
            NATURAL_URANIUM_INGOT   = REGISTRATE.item("natural_uranium_ingot", Item::new).register(),
            NATURAL_URANIUM_NUGGET  = REGISTRATE.item("natural_uranium_nugget", Item::new).register(),
            FUEL_ROD                = REGISTRATE.item("fuel_rod", Item::new).register(),
            DEPLETED_URANIUM_INGOT  = REGISTRATE.item("depleted_uranium_ingot", Item::new).register(),
            ENRICHED_URANIUM_NUGGET = REGISTRATE.item("enriched_uranium_nugget", Item::new).register(),
            DEPLETED_URANIUM_NUGGET = REGISTRATE.item("depleted_uranium_nugget", Item::new).register(),
            RAW_URANIUM             = REGISTRATE.item("raw_uranium", Item::new).register(),
            ENRICHED_URANIUM_INGOT  = REGISTRATE.item("enriched_uranium_ingot", Item::new).register(),
            TURBINE_CASING          =
                    REGISTRATE.item("turbine_casing", Item::new)
                            .model((c, p) ->
                                    p.withExistingParent(c.getName(), p.modLoc("block/turbine_stage/casing")))
                            .register(),
            DOSIMETER               = REGISTRATE.item("dosimeter", Item::new).register();

    public static void register() {
    }
}