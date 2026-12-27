package com.nothingmaps.core.domain.place

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.PoiCategory

/**
 * Traducción de etiquetas OSM (`key=value`) a [PoiCategory] y a su nombre en el idioma de la interfaz (español,
 * inglés o portugués). Solo datos de OpenStreetMap
 * (decisión del cliente: nada de Foursquare/Google/Overture). Lo comparten Photon (búsqueda), la ficha (etiquetas
 * del elemento) y el mapa (los `class`/`subclass` de OpenMapTiles salen de estas mismas etiquetas).
 */
object OsmPoi {

    /** Claves OSM que Photon devuelve para lugares «con nombre» que se tratan como POI. */
    val POI_KEYS: Set<String> = setOf(
        "amenity", "shop", "tourism", "leisure", "historic", "craft", "office", "healthcare", "natural", "man_made",
    )

    private val MAN_MADE_POIS = setOf(
        "lighthouse", "windmill", "watermill", "water_tower", "obelisk", "tower", "observatory", "works",
    )

    /** `man_made=*` solo cuenta si es un hito (faro, molino…): la clave entera trae embarcaderos, tuberías, etc. */
    fun isPoi(key: String?, value: String?): Boolean = when (key) {
        null -> false
        "man_made" -> value in MAN_MADE_POIS
        else -> key in POI_KEYS
    }

    fun categoryFor(key: String?, value: String?): PoiCategory = when (key) {
        "historic" -> when (value) {
            "castle", "fort", "fortress", "citywalls", "city_gate" -> PoiCategory.CASTILLO
            "church", "monastery", "chapel" -> PoiCategory.IGLESIA
            else -> PoiCategory.MONUMENTO
        }
        "building" -> when (value) {
            "castle" -> PoiCategory.CASTILLO
            "church", "chapel", "cathedral", "monastery", "mosque", "synagogue", "temple", "shrine" -> PoiCategory.IGLESIA
            "hotel" -> PoiCategory.HOTEL
            "supermarket" -> PoiCategory.SUPER
            else -> PoiCategory.OTRO
        }
        "amenity" -> amenityCategory(value)
        "shop" -> shopCategory(value)
        "tourism" -> when (value) {
            "museum", "gallery" -> PoiCategory.MUSEO
            "viewpoint" -> PoiCategory.MIRADOR
            "hotel", "hostel", "guest_house", "motel", "apartment", "chalet", "camp_site", "caravan_site", "alpine_hut" -> PoiCategory.HOTEL
            "attraction", "artwork" -> PoiCategory.MONUMENTO
            "zoo", "aquarium", "theme_park" -> PoiCategory.PARQUE
            else -> PoiCategory.OTRO
        }
        "leisure" -> when (value) {
            "park", "garden", "playground", "nature_reserve", "dog_park" -> PoiCategory.PARQUE
            "beach_resort" -> PoiCategory.PLAYA
            else -> PoiCategory.OTRO
        }
        "natural" -> if (value == "beach") PoiCategory.PLAYA else PoiCategory.OTRO
        "man_made" -> if (value in MAN_MADE_POIS) PoiCategory.MONUMENTO else PoiCategory.OTRO
        "healthcare" -> PoiCategory.SALUD
        "highway" -> if (value == "bus_stop") PoiCategory.BUS else PoiCategory.OTRO
        // Con la clave sola no se distingue el metro del tren (`railway=station` + `station=subway`): quien tenga
        // todas las etiquetas usa [transitCategory].
        "railway" -> when (value) {
            "station", "halt" -> PoiCategory.TREN
            "tram_stop" -> PoiCategory.TRANVIA
            "subway_entrance" -> PoiCategory.METRO
            "train_station_entrance" -> PoiCategory.TREN
            else -> PoiCategory.OTRO
        }
        "aerialway" -> if (value == "station") PoiCategory.TELEFERICO else PoiCategory.OTRO
        "office" -> PoiCategory.OTRO
        else -> PoiCategory.OTRO
    }

    /** Categorías de transporte público: infraestructura, no negocios. */
    val TRANSIT_CATEGORIES: Set<PoiCategory> = setOf(
        PoiCategory.BUS, PoiCategory.METRO, PoiCategory.TREN, PoiCategory.TRANVIA, PoiCategory.FERRY, PoiCategory.TELEFERICO,
    )

    /** Claves OSM de una parada o estación (para preferirlas al casar un lugar del mapa con su elemento de OSM). */
    fun isTransitTag(key: String?, value: String?): Boolean = when (key) {
        "railway" -> value in setOf("station", "halt", "tram_stop", "subway_entrance", "train_station_entrance")
        "highway" -> value == "bus_stop"
        "amenity" -> value == "bus_station" || value == "ferry_terminal"
        "aerialway" -> value == "station"
        "public_transport" -> value == "station" || value == "platform" || value == "stop_position"
        else -> false
    }

    /**
     * Categoría de transporte de un elemento con todas sus etiquetas, o null si no es una parada. Distingue el metro
     * y el metro ligero del tren, cosa que `railway=station` solo no dice.
     */
    fun transitCategory(tags: Map<String, String>): PoiCategory? {
        val station = tags["station"]
        return when (tags["railway"]) {
            "subway_entrance" -> PoiCategory.METRO
            "train_station_entrance" -> PoiCategory.TREN
            "tram_stop" -> PoiCategory.TRANVIA
            "station", "halt" -> when {
                station == "subway" || (tags["subway"] == "yes" && tags["train"] != "yes") -> PoiCategory.METRO
                station == "light_rail" || station == "tram" || station == "monorail" -> PoiCategory.TRANVIA
                else -> PoiCategory.TREN
            }
            else -> when {
                tags["amenity"] == "ferry_terminal" -> PoiCategory.FERRY
                tags["aerialway"] == "station" -> PoiCategory.TELEFERICO
                tags["highway"] == "bus_stop" || tags["amenity"] == "bus_station" -> PoiCategory.BUS
                else -> null
            }
        }
    }

    /** Etiqueta precisa de una estación que la pareja `key=value` no da («Estación de metro», no «de tren»), o null. */
    fun transitLabel(tags: Map<String, String>): String? {
        val railway = tags["railway"]
        if (railway != "station" && railway != "halt") return null
        return when (transitCategory(tags)) {
            PoiCategory.METRO -> tr("Estación de metro", "Metro station", "Estação de metrô", ptPt = "Estação de metro")
            PoiCategory.TRANVIA -> tr("Parada de metro ligero", "Light rail station", "Estação de VLT", ptPt = "Estação de metro ligeiro")
            else -> null
        }
    }

    private fun amenityCategory(value: String?): PoiCategory = when (value) {
        "parking", "bicycle_parking", "motorcycle_parking" -> PoiCategory.PARKING
        "place_of_worship" -> PoiCategory.IGLESIA
        "townhall", "community_centre", "courthouse" -> PoiCategory.AYUNTAMIENTO
        "cafe", "ice_cream" -> PoiCategory.CAFE
        "marketplace" -> PoiCategory.MERCADO
        "pharmacy" -> PoiCategory.FARMACIA
        "fuel", "charging_station" -> PoiCategory.GASOLINERA
        "bus_station" -> PoiCategory.BUS
        "ferry_terminal" -> PoiCategory.FERRY
        "hospital", "clinic", "doctors", "dentist", "veterinary" -> PoiCategory.SALUD
        "restaurant", "fast_food", "food_court" -> PoiCategory.RESTAURANTE
        "bar", "pub", "biergarten", "nightclub" -> PoiCategory.BAR
        "bank", "atm" -> PoiCategory.BANCO
        "school", "kindergarten", "college", "university" -> PoiCategory.COLEGIO
        "theatre", "arts_centre", "library" -> PoiCategory.MUSEO
        else -> PoiCategory.OTRO
    }

    private fun shopCategory(value: String?): PoiCategory = when (value) {
        "supermarket", "convenience", "greengrocer", "grocery", "deli", "butcher", "seafood", "farm", "health_food" -> PoiCategory.SUPER
        "mall", "department_store" -> PoiCategory.MERCADO
        null -> PoiCategory.OTRO
        else -> PoiCategory.TIENDA
    }

    /**
     * Etiqueta de categoría para un `key=value` en el idioma de la interfaz ([Lang.current]; sin Android: para la
     * lista de Buscar y la ficha).
     */
    fun labelFor(key: String?, value: String?, fallback: PoiCategory = categoryFor(key, value)): String {
        val specific = if (key != null && value != null) specificLabel("$key=$value", Lang.current) else null
        return specific ?: defaultLabel(fallback)
    }

    private fun specificLabel(tag: String, lang: Lang): String? = when (lang) {
        Lang.ES -> LABELS_ES[tag]
        Lang.EN -> LABELS_EN[tag]
        Lang.PT -> LABELS_PT[tag]
        Lang.PT_PT -> LABELS_PT_PT[tag] ?: LABELS_PT[tag]
    }

    /** Nombre de una categoría (en el idioma de la interfaz) cuando no hay etiqueta más precisa. */
    fun defaultLabel(category: PoiCategory): String = when (category) {
        PoiCategory.CASTILLO -> tr("Castillo", "Castle", "Castelo")
        PoiCategory.PARKING -> tr("Aparcamiento", "Parking", "Estacionamento")
        PoiCategory.IGLESIA -> tr("Iglesia", "Church", "Igreja")
        PoiCategory.AYUNTAMIENTO -> tr("Ayuntamiento", "City hall", "Prefeitura", ptPt = "Câmara municipal")
        PoiCategory.MUSEO -> tr("Museo", "Museum", "Museu")
        PoiCategory.CAFE -> tr("Café", "Café", "Café")
        PoiCategory.MERCADO -> tr("Mercado", "Market", "Mercado")
        PoiCategory.FARMACIA -> tr("Farmacia", "Pharmacy", "Farmácia")
        PoiCategory.GASOLINERA -> tr("Gasolinera", "Gas station", "Posto de gasolina", ptPt = "Bomba de gasolina")
        PoiCategory.BUS -> tr("Autobús", "Bus", "Ônibus", ptPt = "Autocarro")
        PoiCategory.SALUD -> tr("Salud", "Health", "Saúde")
        PoiCategory.PLAYA -> tr("Playa", "Beach", "Praia")
        PoiCategory.RESTAURANTE -> tr("Restaurante", "Restaurant", "Restaurante")
        PoiCategory.SUPER -> tr("Súper", "Supermarket", "Supermercado")
        PoiCategory.COLEGIO -> tr("Colegio", "School", "Escola")
        PoiCategory.MIRADOR -> tr("Mirador", "Viewpoint", "Mirante", ptPt = "Miradouro")
        PoiCategory.PARQUE -> tr("Parque", "Park", "Parque")
        // El inglés es el idioma de todo el que no usa español ni portugués: «Metro» y «Tram» se entienden en todas partes.
        PoiCategory.METRO -> tr("Metro", "Metro", "Metrô", ptPt = "Metro")
        PoiCategory.TREN -> tr("Tren", "Train", "Trem", ptPt = "Comboio")
        PoiCategory.TRANVIA -> tr("Tranvía", "Tram", "Bonde", ptPt = "Elétrico")
        PoiCategory.FERRY -> tr("Ferri", "Ferry", "Balsa", ptPt = "Ferry")
        PoiCategory.TELEFERICO -> tr("Teleférico", "Cable car", "Teleférico")
        PoiCategory.BAR -> tr("Bar", "Bar", "Bar")
        PoiCategory.TIENDA -> tr("Tienda", "Shop", "Loja")
        PoiCategory.BANCO -> tr("Banco", "Bank", "Banco")
        PoiCategory.HOTEL -> tr("Alojamiento", "Lodging", "Hospedagem", ptPt = "Alojamento")
        PoiCategory.MONUMENTO -> tr("Monumento", "Monument", "Monumento")
        PoiCategory.OTRO -> tr("Lugar", "Place", "Lugar", ptPt = "Local")
    }

    /** Etiquetas en español (las de siempre). */
    internal val LABELS_ES: Map<String, String> = mapOf(
        // Restauración y copas
        "amenity=restaurant" to "Restaurante",
        "amenity=fast_food" to "Comida rápida",
        "amenity=food_court" to "Zona de restauración",
        "amenity=cafe" to "Cafetería",
        "amenity=bar" to "Bar",
        "amenity=pub" to "Pub",
        "amenity=biergarten" to "Cervecería al aire libre",
        "amenity=nightclub" to "Discoteca",
        "amenity=ice_cream" to "Heladería",
        // Servicios y finanzas
        "amenity=bank" to "Banco",
        "amenity=atm" to "Cajero automático",
        "amenity=pharmacy" to "Farmacia",
        "amenity=post_office" to "Correos",
        "amenity=post_box" to "Buzón",
        "amenity=police" to "Policía",
        "amenity=fire_station" to "Bomberos",
        "amenity=toilets" to "Aseos",
        "amenity=drinking_water" to "Fuente de agua",
        "amenity=fuel" to "Gasolinera",
        "amenity=charging_station" to "Punto de recarga",
        "amenity=car_wash" to "Lavadero de coches",
        "amenity=car_rental" to "Alquiler de coches",
        "amenity=bicycle_rental" to "Alquiler de bicicletas",
        "amenity=taxi" to "Parada de taxis",
        "amenity=bus_station" to "Estación de autobuses",
        "amenity=parking" to "Aparcamiento",
        "amenity=marketplace" to "Mercado",
        "amenity=townhall" to "Ayuntamiento",
        "amenity=community_centre" to "Centro social",
        "amenity=courthouse" to "Juzgado",
        "amenity=library" to "Biblioteca",
        "amenity=theatre" to "Teatro",
        "amenity=cinema" to "Cine",
        "amenity=arts_centre" to "Centro de arte",
        "amenity=place_of_worship" to "Iglesia",
        "amenity=school" to "Colegio",
        "amenity=kindergarten" to "Guardería",
        "amenity=college" to "Instituto",
        "amenity=university" to "Universidad",
        "amenity=hospital" to "Hospital",
        "amenity=clinic" to "Clínica",
        "amenity=doctors" to "Médico",
        "amenity=dentist" to "Dentista",
        "amenity=veterinary" to "Veterinario",
        // Tiendas
        "shop=supermarket" to "Supermercado",
        "shop=convenience" to "Tienda de alimentación",
        "shop=greengrocer" to "Frutería",
        "shop=grocery" to "Tienda de comestibles",
        "shop=deli" to "Charcutería",
        "shop=butcher" to "Carnicería",
        "shop=seafood" to "Pescadería",
        "shop=bakery" to "Panadería",
        "shop=pastry" to "Pastelería",
        "shop=confectionery" to "Confitería",
        "shop=chocolate" to "Chocolatería",
        "shop=coffee" to "Tienda de café",
        "shop=alcohol" to "Licorería",
        "shop=beverages" to "Bebidas",
        "shop=wine" to "Vinoteca",
        "shop=clothes" to "Tienda de ropa",
        "shop=shoes" to "Zapatería",
        "shop=bag" to "Tienda de bolsos",
        "shop=boutique" to "Boutique",
        "shop=jewelry" to "Joyería",
        "shop=watches" to "Relojería",
        "shop=hairdresser" to "Peluquería",
        "shop=beauty" to "Centro de estética",
        "shop=cosmetics" to "Perfumería y cosmética",
        "shop=perfumery" to "Perfumería",
        "shop=optician" to "Óptica",
        "shop=hearing_aids" to "Audífonos",
        "shop=chemist" to "Droguería",
        "shop=hardware" to "Ferretería",
        "shop=doityourself" to "Bricolaje",
        "shop=paint" to "Pinturas",
        "shop=electronics" to "Electrónica",
        "shop=computer" to "Informática",
        "shop=mobile_phone" to "Tienda de móviles",
        "shop=telecommunication" to "Telecomunicaciones",
        "shop=copyshop" to "Copistería",
        "shop=stationery" to "Papelería",
        "shop=books" to "Librería",
        "shop=newsagent" to "Kiosco de prensa",
        "shop=kiosk" to "Kiosco",
        "shop=tobacco" to "Estanco",
        "shop=florist" to "Floristería",
        "shop=garden_centre" to "Vivero",
        "shop=pet" to "Tienda de mascotas",
        "shop=toys" to "Juguetería",
        "shop=gift" to "Tienda de regalos",
        "shop=furniture" to "Tienda de muebles",
        "shop=interior_decoration" to "Decoración",
        "shop=bed" to "Colchonería",
        "shop=carpet" to "Alfombras",
        "shop=fabric" to "Telas",
        "shop=tailor" to "Sastrería",
        "shop=sports" to "Tienda de deportes",
        "shop=outdoor" to "Tienda de montaña",
        "shop=bicycle" to "Tienda de bicicletas",
        "shop=motorcycle" to "Tienda de motos",
        "shop=car" to "Concesionario",
        "shop=car_repair" to "Taller mecánico",
        "shop=car_parts" to "Recambios",
        "shop=tyres" to "Neumáticos",
        "shop=laundry" to "Lavandería",
        "shop=dry_cleaning" to "Tintorería",
        "shop=travel_agency" to "Agencia de viajes",
        "shop=ticket" to "Venta de entradas",
        "shop=tattoo" to "Estudio de tatuajes",
        "shop=massage" to "Masajes",
        "shop=photo" to "Fotografía",
        "shop=second_hand" to "Segunda mano",
        "shop=antiques" to "Antigüedades",
        "shop=charity" to "Tienda solidaria",
        "shop=variety_store" to "Todo a cien",
        "shop=general" to "Tienda general",
        "shop=mall" to "Centro comercial",
        "shop=department_store" to "Grandes almacenes",
        "shop=locksmith" to "Cerrajería",
        "shop=video_games" to "Videojuegos",
        "shop=music" to "Tienda de música",
        "shop=musical_instrument" to "Instrumentos musicales",
        "shop=art" to "Tienda de arte",
        "shop=craft" to "Manualidades",
        "shop=wholesale" to "Mayorista",
        "shop=frozen_food" to "Congelados",
        "shop=health_food" to "Herbolario",
        "shop=farm" to "Tienda de granja",
        // Oficinas
        "office=telecommunication" to "Oficina de telecomunicaciones",
        "office=estate_agent" to "Inmobiliaria",
        "office=insurance" to "Seguros",
        "office=lawyer" to "Abogado",
        "office=notary" to "Notaría",
        "office=accountant" to "Asesoría",
        "office=tax_advisor" to "Asesoría fiscal",
        "office=financial" to "Servicios financieros",
        "office=travel_agent" to "Agencia de viajes",
        "office=government" to "Administración pública",
        "office=company" to "Empresa",
        "office=architect" to "Arquitecto",
        "office=employment_agency" to "Agencia de empleo",
        "office=association" to "Asociación",
        "office=ngo" to "ONG",
        "office=courier" to "Mensajería",
        "office=coworking" to "Coworking",
        // Alojamiento y turismo
        "tourism=hotel" to "Hotel",
        "tourism=hostel" to "Albergue",
        "tourism=guest_house" to "Casa de huéspedes",
        "tourism=motel" to "Motel",
        "tourism=apartment" to "Apartamento turístico",
        "tourism=chalet" to "Chalet",
        "tourism=camp_site" to "Camping",
        "tourism=caravan_site" to "Área de caravanas",
        "tourism=alpine_hut" to "Refugio",
        "tourism=museum" to "Museo",
        "tourism=gallery" to "Galería de arte",
        "tourism=viewpoint" to "Mirador",
        "tourism=attraction" to "Atracción turística",
        "tourism=artwork" to "Obra de arte",
        "tourism=information" to "Información turística",
        "tourism=zoo" to "Zoo",
        "tourism=aquarium" to "Acuario",
        "tourism=theme_park" to "Parque temático",
        // Patrimonio
        "historic=castle" to "Castillo",
        "historic=fort" to "Fuerte",
        "historic=fortress" to "Fortaleza",
        "historic=monument" to "Monumento",
        "historic=memorial" to "Memorial",
        "historic=ruins" to "Ruinas",
        "historic=archaeological_site" to "Yacimiento arqueológico",
        "historic=wayside_cross" to "Cruz de camino",
        "historic=wayside_shrine" to "Capilla de camino",
        "historic=church" to "Iglesia",
        "historic=monastery" to "Monasterio",
        "historic=chapel" to "Ermita",
        "historic=tower" to "Torre histórica",
        "historic=city_gate" to "Puerta de la ciudad",
        "historic=citywalls" to "Muralla",
        "historic=manor" to "Casa señorial",
        "historic=tomb" to "Tumba",
        "historic=aqueduct" to "Acueducto",
        "historic=bridge" to "Puente histórico",
        "historic=building" to "Edificio histórico",
        "man_made=lighthouse" to "Faro",
        "man_made=windmill" to "Molino de viento",
        "man_made=watermill" to "Molino de agua",
        "man_made=water_tower" to "Depósito de agua",
        "man_made=tower" to "Torre",
        "man_made=obelisk" to "Obelisco",
        "building=church" to "Iglesia",
        "building=chapel" to "Ermita",
        "building=cathedral" to "Catedral",
        "building=monastery" to "Monasterio",
        "building=mosque" to "Mezquita",
        "building=synagogue" to "Sinagoga",
        "building=castle" to "Castillo",
        // Ocio y naturaleza
        "leisure=park" to "Parque",
        "leisure=garden" to "Jardín",
        "leisure=playground" to "Zona de juegos",
        "leisure=dog_park" to "Parque canino",
        "leisure=nature_reserve" to "Reserva natural",
        "leisure=beach_resort" to "Playa",
        "leisure=sports_centre" to "Polideportivo",
        "leisure=fitness_centre" to "Gimnasio",
        "leisure=swimming_pool" to "Piscina",
        "leisure=pitch" to "Pista deportiva",
        "leisure=golf_course" to "Campo de golf",
        "leisure=marina" to "Puerto deportivo",
        "leisure=stadium" to "Estadio",
        "natural=beach" to "Playa",
        "natural=peak" to "Pico",
        "natural=spring" to "Manantial",
        "natural=cave_entrance" to "Cueva",
        "natural=cliff" to "Acantilado",
        "natural=bay" to "Bahía",
        "natural=cape" to "Cabo",
        "natural=hot_spring" to "Aguas termales",
        "highway=bus_stop" to "Parada de autobús",
        "railway=station" to "Estación de tren",
        "railway=halt" to "Apeadero",
        "railway=tram_stop" to "Parada de tranvía",
        "railway=subway_entrance" to "Acceso al metro",
        "railway=train_station_entrance" to "Acceso a la estación",
        "amenity=ferry_terminal" to "Terminal de ferri",
        "aerialway=station" to "Estación de teleférico",
        "healthcare=pharmacy" to "Farmacia",
        "healthcare=hospital" to "Hospital",
        "healthcare=clinic" to "Clínica",
        "healthcare=doctor" to "Médico",
        "healthcare=dentist" to "Dentista",
        "healthcare=physiotherapist" to "Fisioterapeuta",
        "craft=carpenter" to "Carpintería",
        "craft=electrician" to "Electricista",
        "craft=plumber" to "Fontanero",
        "craft=shoemaker" to "Zapatero",
        "craft=brewery" to "Cervecería artesanal",
        "craft=winery" to "Bodega",
    )

    /** Las mismas etiquetas en inglés (EE. UU.). */
    internal val LABELS_EN: Map<String, String> = mapOf(
        "amenity=restaurant" to "Restaurant",
        "amenity=fast_food" to "Fast food",
        "amenity=food_court" to "Food court",
        "amenity=cafe" to "Café",
        "amenity=bar" to "Bar",
        "amenity=pub" to "Pub",
        "amenity=biergarten" to "Beer garden",
        "amenity=nightclub" to "Nightclub",
        "amenity=ice_cream" to "Ice cream shop",
        "amenity=bank" to "Bank",
        "amenity=atm" to "ATM",
        "amenity=pharmacy" to "Pharmacy",
        "amenity=post_office" to "Post office",
        "amenity=post_box" to "Mailbox",
        "amenity=police" to "Police",
        "amenity=fire_station" to "Fire station",
        "amenity=toilets" to "Restrooms",
        "amenity=drinking_water" to "Drinking water",
        "amenity=fuel" to "Gas station",
        "amenity=charging_station" to "Charging station",
        "amenity=car_wash" to "Car wash",
        "amenity=car_rental" to "Car rental",
        "amenity=bicycle_rental" to "Bike rental",
        "amenity=taxi" to "Taxi stand",
        "amenity=bus_station" to "Bus station",
        "amenity=parking" to "Parking",
        "amenity=marketplace" to "Market",
        "amenity=townhall" to "City hall",
        "amenity=community_centre" to "Community center",
        "amenity=courthouse" to "Courthouse",
        "amenity=library" to "Library",
        "amenity=theatre" to "Theater",
        "amenity=cinema" to "Movie theater",
        "amenity=arts_centre" to "Arts center",
        "amenity=place_of_worship" to "Place of worship",
        "amenity=school" to "School",
        "amenity=kindergarten" to "Preschool",
        "amenity=college" to "College",
        "amenity=university" to "University",
        "amenity=hospital" to "Hospital",
        "amenity=clinic" to "Clinic",
        "amenity=doctors" to "Doctor",
        "amenity=dentist" to "Dentist",
        "amenity=veterinary" to "Veterinarian",
        "shop=supermarket" to "Supermarket",
        "shop=convenience" to "Convenience store",
        "shop=greengrocer" to "Greengrocer",
        "shop=grocery" to "Grocery store",
        "shop=deli" to "Deli",
        "shop=butcher" to "Butcher shop",
        "shop=seafood" to "Seafood market",
        "shop=bakery" to "Bakery",
        "shop=pastry" to "Pastry shop",
        "shop=confectionery" to "Candy store",
        "shop=chocolate" to "Chocolate shop",
        "shop=coffee" to "Coffee store",
        "shop=alcohol" to "Liquor store",
        "shop=beverages" to "Beverages",
        "shop=wine" to "Wine shop",
        "shop=clothes" to "Clothing store",
        "shop=shoes" to "Shoe store",
        "shop=bag" to "Bag store",
        "shop=boutique" to "Boutique",
        "shop=jewelry" to "Jewelry store",
        "shop=watches" to "Watch store",
        "shop=hairdresser" to "Hair salon",
        "shop=beauty" to "Beauty salon",
        "shop=cosmetics" to "Cosmetics",
        "shop=perfumery" to "Perfume store",
        "shop=optician" to "Optician",
        "shop=hearing_aids" to "Hearing aids",
        "shop=chemist" to "Drugstore",
        "shop=hardware" to "Hardware store",
        "shop=doityourself" to "Home improvement",
        "shop=paint" to "Paint store",
        "shop=electronics" to "Electronics",
        "shop=computer" to "Computer store",
        "shop=mobile_phone" to "Phone store",
        "shop=telecommunication" to "Telecom",
        "shop=copyshop" to "Copy shop",
        "shop=stationery" to "Stationery store",
        "shop=books" to "Bookstore",
        "shop=newsagent" to "Newsstand",
        "shop=kiosk" to "Kiosk",
        "shop=tobacco" to "Tobacco shop",
        "shop=florist" to "Florist",
        "shop=garden_centre" to "Garden center",
        "shop=pet" to "Pet store",
        "shop=toys" to "Toy store",
        "shop=gift" to "Gift shop",
        "shop=furniture" to "Furniture store",
        "shop=interior_decoration" to "Home decor",
        "shop=bed" to "Mattress store",
        "shop=carpet" to "Carpets",
        "shop=fabric" to "Fabrics",
        "shop=tailor" to "Tailor",
        "shop=sports" to "Sporting goods",
        "shop=outdoor" to "Outdoor store",
        "shop=bicycle" to "Bike shop",
        "shop=motorcycle" to "Motorcycle shop",
        "shop=car" to "Car dealer",
        "shop=car_repair" to "Auto repair",
        "shop=car_parts" to "Auto parts",
        "shop=tyres" to "Tire shop",
        "shop=laundry" to "Laundromat",
        "shop=dry_cleaning" to "Dry cleaner",
        "shop=travel_agency" to "Travel agency",
        "shop=ticket" to "Ticket office",
        "shop=tattoo" to "Tattoo studio",
        "shop=massage" to "Massage",
        "shop=photo" to "Photography",
        "shop=second_hand" to "Second-hand",
        "shop=antiques" to "Antiques",
        "shop=charity" to "Charity shop",
        "shop=variety_store" to "Variety store",
        "shop=general" to "General store",
        "shop=mall" to "Shopping mall",
        "shop=department_store" to "Department store",
        "shop=locksmith" to "Locksmith",
        "shop=video_games" to "Video games",
        "shop=music" to "Music store",
        "shop=musical_instrument" to "Musical instruments",
        "shop=art" to "Art store",
        "shop=craft" to "Crafts",
        "shop=wholesale" to "Wholesale",
        "shop=frozen_food" to "Frozen food",
        "shop=health_food" to "Health food store",
        "shop=farm" to "Farm shop",
        "office=telecommunication" to "Telecom office",
        "office=estate_agent" to "Real estate agency",
        "office=insurance" to "Insurance",
        "office=lawyer" to "Lawyer",
        "office=notary" to "Notary",
        "office=accountant" to "Accountant",
        "office=tax_advisor" to "Tax advisor",
        "office=financial" to "Financial services",
        "office=travel_agent" to "Travel agency",
        "office=government" to "Government office",
        "office=company" to "Company",
        "office=architect" to "Architect",
        "office=employment_agency" to "Employment agency",
        "office=association" to "Association",
        "office=ngo" to "NGO",
        "office=courier" to "Courier",
        "office=coworking" to "Coworking",
        "tourism=hotel" to "Hotel",
        "tourism=hostel" to "Hostel",
        "tourism=guest_house" to "Guest house",
        "tourism=motel" to "Motel",
        "tourism=apartment" to "Vacation rental",
        "tourism=chalet" to "Chalet",
        "tourism=camp_site" to "Campground",
        "tourism=caravan_site" to "RV park",
        "tourism=alpine_hut" to "Mountain hut",
        "tourism=museum" to "Museum",
        "tourism=gallery" to "Art gallery",
        "tourism=viewpoint" to "Viewpoint",
        "tourism=attraction" to "Tourist attraction",
        "tourism=artwork" to "Artwork",
        "tourism=information" to "Tourist information",
        "tourism=zoo" to "Zoo",
        "tourism=aquarium" to "Aquarium",
        "tourism=theme_park" to "Theme park",
        "historic=castle" to "Castle",
        "historic=fort" to "Fort",
        "historic=fortress" to "Fortress",
        "historic=monument" to "Monument",
        "historic=memorial" to "Memorial",
        "historic=ruins" to "Ruins",
        "historic=archaeological_site" to "Archaeological site",
        "historic=wayside_cross" to "Wayside cross",
        "historic=wayside_shrine" to "Wayside shrine",
        "historic=church" to "Church",
        "historic=monastery" to "Monastery",
        "historic=chapel" to "Chapel",
        "historic=tower" to "Historic tower",
        "historic=city_gate" to "City gate",
        "historic=citywalls" to "City walls",
        "historic=manor" to "Manor house",
        "historic=tomb" to "Tomb",
        "historic=aqueduct" to "Aqueduct",
        "historic=bridge" to "Historic bridge",
        "historic=building" to "Historic building",
        "man_made=lighthouse" to "Lighthouse",
        "man_made=windmill" to "Windmill",
        "man_made=watermill" to "Watermill",
        "man_made=water_tower" to "Water tower",
        "man_made=tower" to "Tower",
        "man_made=obelisk" to "Obelisk",
        "building=church" to "Church",
        "building=chapel" to "Chapel",
        "building=cathedral" to "Cathedral",
        "building=monastery" to "Monastery",
        "building=mosque" to "Mosque",
        "building=synagogue" to "Synagogue",
        "building=castle" to "Castle",
        "leisure=park" to "Park",
        "leisure=garden" to "Garden",
        "leisure=playground" to "Playground",
        "leisure=dog_park" to "Dog park",
        "leisure=nature_reserve" to "Nature reserve",
        "leisure=beach_resort" to "Beach",
        "leisure=sports_centre" to "Sports center",
        "leisure=fitness_centre" to "Gym",
        "leisure=swimming_pool" to "Swimming pool",
        "leisure=pitch" to "Sports field",
        "leisure=golf_course" to "Golf course",
        "leisure=marina" to "Marina",
        "leisure=stadium" to "Stadium",
        "natural=beach" to "Beach",
        "natural=peak" to "Peak",
        "natural=spring" to "Spring",
        "natural=cave_entrance" to "Cave",
        "natural=cliff" to "Cliff",
        "natural=bay" to "Bay",
        "natural=cape" to "Cape",
        "natural=hot_spring" to "Hot springs",
        "highway=bus_stop" to "Bus stop",
        "railway=station" to "Train station",
        "railway=halt" to "Train stop",
        "railway=tram_stop" to "Tram stop",
        "railway=subway_entrance" to "Metro entrance",
        "railway=train_station_entrance" to "Station entrance",
        "amenity=ferry_terminal" to "Ferry terminal",
        "aerialway=station" to "Cable car station",
        "healthcare=pharmacy" to "Pharmacy",
        "healthcare=hospital" to "Hospital",
        "healthcare=clinic" to "Clinic",
        "healthcare=doctor" to "Doctor",
        "healthcare=dentist" to "Dentist",
        "healthcare=physiotherapist" to "Physical therapist",
        "craft=carpenter" to "Carpenter",
        "craft=electrician" to "Electrician",
        "craft=plumber" to "Plumber",
        "craft=shoemaker" to "Shoe repair",
        "craft=brewery" to "Craft brewery",
        "craft=winery" to "Winery",
    )

    /** En portugués de Brasil (también la base de Portugal). */
    internal val LABELS_PT: Map<String, String> = mapOf(
        "amenity=restaurant" to "Restaurante",
        "amenity=fast_food" to "Fast-food",
        "amenity=food_court" to "Praça de alimentação",
        "amenity=cafe" to "Cafeteria",
        "amenity=bar" to "Bar",
        "amenity=pub" to "Pub",
        "amenity=biergarten" to "Cervejaria ao ar livre",
        "amenity=nightclub" to "Casa noturna",
        "amenity=ice_cream" to "Sorveteria",
        "amenity=bank" to "Banco",
        "amenity=atm" to "Caixa eletrônico",
        "amenity=pharmacy" to "Farmácia",
        "amenity=post_office" to "Correios",
        "amenity=post_box" to "Caixa de correio",
        "amenity=police" to "Polícia",
        "amenity=fire_station" to "Bombeiros",
        "amenity=toilets" to "Banheiros",
        "amenity=drinking_water" to "Bebedouro",
        "amenity=fuel" to "Posto de gasolina",
        "amenity=charging_station" to "Ponto de recarga",
        "amenity=car_wash" to "Lava-rápido",
        "amenity=car_rental" to "Aluguel de carros",
        "amenity=bicycle_rental" to "Aluguel de bicicletas",
        "amenity=taxi" to "Ponto de táxi",
        "amenity=bus_station" to "Rodoviária",
        "amenity=parking" to "Estacionamento",
        "amenity=marketplace" to "Mercado",
        "amenity=townhall" to "Prefeitura",
        "amenity=community_centre" to "Centro comunitário",
        "amenity=courthouse" to "Fórum",
        "amenity=library" to "Biblioteca",
        "amenity=theatre" to "Teatro",
        "amenity=cinema" to "Cinema",
        "amenity=arts_centre" to "Centro cultural",
        "amenity=place_of_worship" to "Local de culto",
        "amenity=school" to "Escola",
        "amenity=kindergarten" to "Creche",
        "amenity=college" to "Faculdade",
        "amenity=university" to "Universidade",
        "amenity=hospital" to "Hospital",
        "amenity=clinic" to "Clínica",
        "amenity=doctors" to "Médico",
        "amenity=dentist" to "Dentista",
        "amenity=veterinary" to "Veterinário",
        "shop=supermarket" to "Supermercado",
        "shop=convenience" to "Loja de conveniência",
        "shop=greengrocer" to "Hortifrúti",
        "shop=grocery" to "Mercearia",
        "shop=deli" to "Delicatéssen",
        "shop=butcher" to "Açougue",
        "shop=seafood" to "Peixaria",
        "shop=bakery" to "Padaria",
        "shop=pastry" to "Confeitaria",
        "shop=confectionery" to "Doceria",
        "shop=chocolate" to "Chocolateria",
        "shop=coffee" to "Loja de café",
        "shop=alcohol" to "Adega",
        "shop=beverages" to "Bebidas",
        "shop=wine" to "Loja de vinhos",
        "shop=clothes" to "Loja de roupas",
        "shop=shoes" to "Sapataria",
        "shop=bag" to "Loja de bolsas",
        "shop=boutique" to "Boutique",
        "shop=jewelry" to "Joalheria",
        "shop=watches" to "Relojoaria",
        "shop=hairdresser" to "Cabeleireiro",
        "shop=beauty" to "Salão de beleza",
        "shop=cosmetics" to "Perfumaria e cosméticos",
        "shop=perfumery" to "Perfumaria",
        "shop=optician" to "Ótica",
        "shop=hearing_aids" to "Aparelhos auditivos",
        "shop=chemist" to "Drogaria",
        "shop=hardware" to "Loja de ferragens",
        "shop=doityourself" to "Material de construção",
        "shop=paint" to "Tintas",
        "shop=electronics" to "Eletrônicos",
        "shop=computer" to "Informática",
        "shop=mobile_phone" to "Loja de celulares",
        "shop=telecommunication" to "Telecomunicações",
        "shop=copyshop" to "Copiadora",
        "shop=stationery" to "Papelaria",
        "shop=books" to "Livraria",
        "shop=newsagent" to "Banca de jornal",
        "shop=kiosk" to "Quiosque",
        "shop=tobacco" to "Tabacaria",
        "shop=florist" to "Floricultura",
        "shop=garden_centre" to "Viveiro",
        "shop=pet" to "Pet shop",
        "shop=toys" to "Loja de brinquedos",
        "shop=gift" to "Loja de presentes",
        "shop=furniture" to "Loja de móveis",
        "shop=interior_decoration" to "Decoração",
        "shop=bed" to "Loja de colchões",
        "shop=carpet" to "Tapetes",
        "shop=fabric" to "Tecidos",
        "shop=tailor" to "Alfaiataria",
        "shop=sports" to "Artigos esportivos",
        "shop=outdoor" to "Loja de montanhismo",
        "shop=bicycle" to "Loja de bicicletas",
        "shop=motorcycle" to "Loja de motos",
        "shop=car" to "Concessionária",
        "shop=car_repair" to "Oficina mecânica",
        "shop=car_parts" to "Autopeças",
        "shop=tyres" to "Pneus",
        "shop=laundry" to "Lavanderia",
        "shop=dry_cleaning" to "Lavanderia a seco",
        "shop=travel_agency" to "Agência de viagens",
        "shop=ticket" to "Venda de ingressos",
        "shop=tattoo" to "Estúdio de tatuagem",
        "shop=massage" to "Massagem",
        "shop=photo" to "Fotografia",
        "shop=second_hand" to "Brechó",
        "shop=antiques" to "Antiquário",
        "shop=charity" to "Bazar beneficente",
        "shop=variety_store" to "Loja de variedades",
        "shop=general" to "Armazém",
        "shop=mall" to "Shopping",
        "shop=department_store" to "Loja de departamentos",
        "shop=locksmith" to "Chaveiro",
        "shop=video_games" to "Videogames",
        "shop=music" to "Loja de música",
        "shop=musical_instrument" to "Instrumentos musicais",
        "shop=art" to "Loja de arte",
        "shop=craft" to "Artesanato",
        "shop=wholesale" to "Atacadista",
        "shop=frozen_food" to "Congelados",
        "shop=health_food" to "Produtos naturais",
        "shop=farm" to "Produtos da fazenda",
        "office=telecommunication" to "Escritório de telecomunicações",
        "office=estate_agent" to "Imobiliária",
        "office=insurance" to "Seguros",
        "office=lawyer" to "Advogado",
        "office=notary" to "Cartório",
        "office=accountant" to "Contabilidade",
        "office=tax_advisor" to "Consultoria tributária",
        "office=financial" to "Serviços financeiros",
        "office=travel_agent" to "Agência de viagens",
        "office=government" to "Órgão público",
        "office=company" to "Empresa",
        "office=architect" to "Arquiteto",
        "office=employment_agency" to "Agência de empregos",
        "office=association" to "Associação",
        "office=ngo" to "ONG",
        "office=courier" to "Serviço de entregas",
        "office=coworking" to "Coworking",
        "tourism=hotel" to "Hotel",
        "tourism=hostel" to "Albergue",
        "tourism=guest_house" to "Pousada",
        "tourism=motel" to "Motel",
        "tourism=apartment" to "Apartamento de temporada",
        "tourism=chalet" to "Chalé",
        "tourism=camp_site" to "Camping",
        "tourism=caravan_site" to "Área para trailers",
        "tourism=alpine_hut" to "Abrigo de montanha",
        "tourism=museum" to "Museu",
        "tourism=gallery" to "Galeria de arte",
        "tourism=viewpoint" to "Mirante",
        "tourism=attraction" to "Atração turística",
        "tourism=artwork" to "Obra de arte",
        "tourism=information" to "Informações turísticas",
        "tourism=zoo" to "Zoológico",
        "tourism=aquarium" to "Aquário",
        "tourism=theme_park" to "Parque temático",
        "historic=castle" to "Castelo",
        "historic=fort" to "Forte",
        "historic=fortress" to "Fortaleza",
        "historic=monument" to "Monumento",
        "historic=memorial" to "Memorial",
        "historic=ruins" to "Ruínas",
        "historic=archaeological_site" to "Sítio arqueológico",
        "historic=wayside_cross" to "Cruzeiro",
        "historic=wayside_shrine" to "Oratório",
        "historic=church" to "Igreja",
        "historic=monastery" to "Mosteiro",
        "historic=chapel" to "Capela",
        "historic=tower" to "Torre histórica",
        "historic=city_gate" to "Portão da cidade",
        "historic=citywalls" to "Muralha",
        "historic=manor" to "Casa senhorial",
        "historic=tomb" to "Túmulo",
        "historic=aqueduct" to "Aqueduto",
        "historic=bridge" to "Ponte histórica",
        "historic=building" to "Edifício histórico",
        "man_made=lighthouse" to "Farol",
        "man_made=windmill" to "Moinho de vento",
        "man_made=watermill" to "Moinho de água",
        "man_made=water_tower" to "Caixa-d'água",
        "man_made=tower" to "Torre",
        "man_made=obelisk" to "Obelisco",
        "building=church" to "Igreja",
        "building=chapel" to "Capela",
        "building=cathedral" to "Catedral",
        "building=monastery" to "Mosteiro",
        "building=mosque" to "Mesquita",
        "building=synagogue" to "Sinagoga",
        "building=castle" to "Castelo",
        "leisure=park" to "Parque",
        "leisure=garden" to "Jardim",
        "leisure=playground" to "Parquinho",
        "leisure=dog_park" to "Parque para cães",
        "leisure=nature_reserve" to "Reserva natural",
        "leisure=beach_resort" to "Praia",
        "leisure=sports_centre" to "Centro esportivo",
        "leisure=fitness_centre" to "Academia",
        "leisure=swimming_pool" to "Piscina",
        "leisure=pitch" to "Quadra esportiva",
        "leisure=golf_course" to "Campo de golfe",
        "leisure=marina" to "Marina",
        "leisure=stadium" to "Estádio",
        "natural=beach" to "Praia",
        "natural=peak" to "Pico",
        "natural=spring" to "Nascente",
        "natural=cave_entrance" to "Caverna",
        "natural=cliff" to "Falésia",
        "natural=bay" to "Baía",
        "natural=cape" to "Cabo",
        "natural=hot_spring" to "Águas termais",
        "highway=bus_stop" to "Ponto de ônibus",
        "railway=station" to "Estação de trem",
        "railway=halt" to "Parada de trem",
        "railway=tram_stop" to "Parada de bonde",
        "railway=subway_entrance" to "Acesso ao metrô",
        "railway=train_station_entrance" to "Acesso à estação",
        "amenity=ferry_terminal" to "Terminal de balsas",
        "aerialway=station" to "Estação de teleférico",
        "healthcare=pharmacy" to "Farmácia",
        "healthcare=hospital" to "Hospital",
        "healthcare=clinic" to "Clínica",
        "healthcare=doctor" to "Médico",
        "healthcare=dentist" to "Dentista",
        "healthcare=physiotherapist" to "Fisioterapeuta",
        "craft=carpenter" to "Marcenaria",
        "craft=electrician" to "Eletricista",
        "craft=plumber" to "Encanador",
        "craft=shoemaker" to "Sapateiro",
        "craft=brewery" to "Cervejaria artesanal",
        "craft=winery" to "Vinícola",
    )

    /** Solo las que Portugal dice distinto que Brasil; el resto sale de [LABELS_PT]. */
    internal val LABELS_PT_PT: Map<String, String> = mapOf(
        "amenity=fast_food" to "Comida rápida",
        "amenity=food_court" to "Zona de restauração",
        "amenity=cafe" to "Café",
        "amenity=nightclub" to "Discoteca",
        "amenity=ice_cream" to "Geladaria",
        "amenity=atm" to "Multibanco",
        "amenity=post_box" to "Marco do correio",
        "amenity=toilets" to "Casas de banho",
        "amenity=fuel" to "Bomba de gasolina",
        "amenity=car_wash" to "Lavagem auto",
        "amenity=car_rental" to "Aluguer de automóveis",
        "amenity=bicycle_rental" to "Aluguer de bicicletas",
        "amenity=taxi" to "Praça de táxis",
        "amenity=bus_station" to "Estação de autocarros",
        "amenity=townhall" to "Câmara municipal",
        "amenity=courthouse" to "Tribunal",
        "amenity=kindergarten" to "Jardim de infância",
        "shop=greengrocer" to "Frutaria",
        "shop=deli" to "Charcutaria",
        "shop=butcher" to "Talho",
        "shop=pastry" to "Pastelaria",
        "shop=confectionery" to "Confeitaria",
        "shop=chocolate" to "Chocolataria",
        "shop=alcohol" to "Garrafeira",
        "shop=wine" to "Garrafeira",
        "shop=clothes" to "Loja de roupa",
        "shop=bag" to "Loja de malas",
        "shop=jewelry" to "Joalharia",
        "shop=beauty" to "Centro de estética",
        "shop=doityourself" to "Bricolage",
        "shop=electronics" to "Eletrónica",
        "shop=mobile_phone" to "Loja de telemóveis",
        "shop=copyshop" to "Reprografia",
        "shop=newsagent" to "Quiosque de jornais",
        "shop=florist" to "Florista",
        "shop=pet" to "Loja de animais",
        "shop=gift" to "Loja de prendas",
        "shop=tailor" to "Alfaiate",
        "shop=sports" to "Artigos de desporto",
        "shop=motorcycle" to "Loja de motas",
        "shop=car" to "Stand de automóveis",
        "shop=car_parts" to "Peças auto",
        "shop=laundry" to "Lavandaria",
        "shop=dry_cleaning" to "Limpeza a seco",
        "shop=ticket" to "Venda de bilhetes",
        "shop=tattoo" to "Estúdio de tatuagens",
        "shop=second_hand" to "Loja de segunda mão",
        "shop=charity" to "Loja solidária",
        "shop=variety_store" to "Bazar",
        "shop=general" to "Loja geral",
        "shop=mall" to "Centro comercial",
        "shop=department_store" to "Grandes armazéns",
        "shop=locksmith" to "Serralheiro",
        "shop=video_games" to "Videojogos",
        "shop=wholesale" to "Armazenista",
        "shop=health_food" to "Ervanária",
        "shop=farm" to "Produtos da quinta",
        "office=notary" to "Notário",
        "office=accountant" to "Contabilista",
        "office=tax_advisor" to "Consultoria fiscal",
        "office=government" to "Serviços públicos",
        "office=employment_agency" to "Agência de emprego",
        "tourism=hostel" to "Hostel",
        "tourism=guest_house" to "Casa de hóspedes",
        "tourism=apartment" to "Alojamento local",
        "tourism=camp_site" to "Parque de campismo",
        "tourism=caravan_site" to "Parque de caravanas",
        "tourism=viewpoint" to "Miradouro",
        "tourism=information" to "Posto de turismo",
        "tourism=zoo" to "Jardim zoológico",
        "historic=archaeological_site" to "Estação arqueológica",
        "historic=wayside_shrine" to "Alminhas",
        "historic=city_gate" to "Porta da cidade",
        "historic=manor" to "Solar",
        "man_made=water_tower" to "Depósito de água",
        "leisure=playground" to "Parque infantil",
        "leisure=dog_park" to "Parque canino",
        "leisure=sports_centre" to "Pavilhão desportivo",
        "leisure=fitness_centre" to "Ginásio",
        "leisure=pitch" to "Campo desportivo",
        "natural=cave_entrance" to "Gruta",
        "natural=hot_spring" to "Termas",
        "highway=bus_stop" to "Paragem de autocarro",
        "railway=station" to "Estação de comboios",
        "railway=halt" to "Apeadeiro",
        "railway=tram_stop" to "Paragem de elétrico",
        "railway=subway_entrance" to "Acesso ao metro",
        "amenity=ferry_terminal" to "Terminal fluvial",
        "craft=carpenter" to "Carpintaria",
        "craft=plumber" to "Canalizador",
        "craft=winery" to "Adega",
    )
}
