package com.jobpilot

/**
 * The states and union territories of India with their larger cities. A place the user picks is either a state ("Kerala") or
 * a city with its state ("Kochi, Kerala"), because some city names exist in two states.
 */
object Places {
    val states: Map<String, List<String>> = mapOf(
        "Andhra Pradesh" to "Visakhapatnam, Vijayawada, Guntur, Nellore, Kurnool, Rajahmundry, Tirupati, Kakinada, Kadapa, Anantapur, Vizianagaram, Eluru, Ongole, Nandyal, Machilipatnam, Amaravati, Chittoor, Srikakulam",
        "Arunachal Pradesh" to "Itanagar, Naharlagun, Pasighat, Tawang",
        "Assam" to "Guwahati, Silchar, Dibrugarh, Jorhat, Nagaon, Tinsukia, Tezpur, Dispur",
        "Bihar" to "Patna, Gaya, Bhagalpur, Muzaffarpur, Purnia, Darbhanga, Bihar Sharif, Arrah, Begusarai, Katihar, Aurangabad, Hajipur",
        "Chhattisgarh" to "Raipur, Bhilai, Bilaspur, Korba, Durg, Rajnandgaon, Raigarh, Jagdalpur",
        "Goa" to "Panaji, Margao, Vasco da Gama, Mapusa, Ponda",
        "Gujarat" to "Ahmedabad, Surat, Vadodara, Rajkot, Bhavnagar, Jamnagar, Junagadh, Gandhinagar, Gandhidham, Anand, Navsari, Morbi, Nadiad, Bharuch, Vapi, Ankleshwar, Mehsana, Bhuj, Valsad",
        "Haryana" to "Gurugram, Faridabad, Panipat, Ambala, Yamunanagar, Rohtak, Hisar, Karnal, Sonipat, Panchkula, Bhiwani, Sirsa, Bahadurgarh, Rewari, Kurukshetra, Manesar",
        "Himachal Pradesh" to "Shimla, Dharamshala, Solan, Mandi, Baddi, Kullu, Manali, Bilaspur, Hamirpur, Una",
        "Jharkhand" to "Ranchi, Jamshedpur, Dhanbad, Bokaro, Deoghar, Hazaribagh, Giridih, Ramgarh",
        "Karnataka" to "Bengaluru, Mysuru, Mangaluru, Hubballi, Dharwad, Belagavi, Kalaburagi, Davanagere, Ballari, Vijayapura, Shivamogga, Tumakuru, Udupi, Manipal, Hassan, Raichur, Hosapete, Bidar, Mandya, Kolar",
        "Kerala" to "Kochi, Thiruvananthapuram, Kozhikode, Thrissur, Palakkad, Kollam, Kannur, Alappuzha, Kottayam, Malappuram, Ernakulam, Pathanamthitta, Idukki, Wayanad, Kasaragod, Kakkanad, Aluva, Angamaly, Perinthalmanna, Manjeri, Tirur, Ponnani, Guruvayur, Chalakudy, Irinjalakuda, Kodungallur, Kunnamkulam, Ottapalam, Mannarkkad, Shoranur, Cherthala, Kayamkulam, Changanassery, Thiruvalla, Pala, Muvattupuzha, Thodupuzha, Perumbavoor, Kothamangalam, Thalassery, Payyanur, Vadakara, Koyilandy, Attingal, Neyyattinkara, Varkala, Technopark, Infopark",
        "Madhya Pradesh" to "Indore, Bhopal, Jabalpur, Gwalior, Ujjain, Sagar, Dewas, Satna, Ratlam, Rewa, Katni, Singrauli, Pithampur",
        "Maharashtra" to "Mumbai, Pune, Nagpur, Thane, Nashik, Navi Mumbai, Aurangabad, Chhatrapati Sambhajinagar, Solapur, Kolhapur, Amravati, Nanded, Sangli, Jalgaon, Akola, Latur, Ahmednagar, Pimpri, Chinchwad, Kalyan, Dombivli, Vasai, Virar, Panvel, Bhiwandi, Satara, Andheri, Hinjewadi",
        "Manipur" to "Imphal, Thoubal, Churachandpur",
        "Meghalaya" to "Shillong, Tura",
        "Mizoram" to "Aizawl, Lunglei",
        "Nagaland" to "Kohima, Dimapur",
        "Odisha" to "Bhubaneswar, Cuttack, Rourkela, Berhampur, Sambalpur, Puri, Balasore, Jharsuguda, Angul",
        "Punjab" to "Ludhiana, Amritsar, Jalandhar, Patiala, Bathinda, Mohali, Hoshiarpur, Pathankot, Moga, Zirakpur, Phagwara",
        "Rajasthan" to "Jaipur, Jodhpur, Kota, Bikaner, Ajmer, Udaipur, Bhilwara, Alwar, Bharatpur, Sikar, Sri Ganganagar, Pali, Neemrana, Bhiwadi",
        "Sikkim" to "Gangtok, Namchi",
        "Tamil Nadu" to "Chennai, Coimbatore, Madurai, Tiruchirappalli, Salem, Tirunelveli, Tiruppur, Vellore, Erode, Thoothukudi, Thanjavur, Dindigul, Hosur, Nagercoil, Karur, Sivakasi, Kanchipuram, Cuddalore, Namakkal, Pollachi, Sholinganallur, Sriperumbudur, Tambaram, Chengalpattu, Ooty",
        "Telangana" to "Hyderabad, Secunderabad, Warangal, Nizamabad, Karimnagar, Khammam, Ramagundam, Mahbubnagar, Hitech City, Gachibowli",
        "Tripura" to "Agartala, Udaipur",
        "Uttar Pradesh" to "Noida, Greater Noida, Lucknow, Kanpur, Ghaziabad, Agra, Varanasi, Meerut, Prayagraj, Bareilly, Aligarh, Moradabad, Saharanpur, Gorakhpur, Jhansi, Mathura, Firozabad, Ayodhya, Muzaffarnagar, Hapur, Hamirpur, Gautam Budh Nagar, Gautam Buddha Nagar",
        "Uttarakhand" to "Dehradun, Haridwar, Roorkee, Haldwani, Rudrapur, Rishikesh, Kashipur, Nainital, Pantnagar",
        "West Bengal" to "Kolkata, Howrah, Durgapur, Asansol, Siliguri, Kharagpur, Haldia, Bardhaman, Malda, Salt Lake, Kalyani, Darjeeling, Baharampur",
        "Andaman and Nicobar Islands" to "Port Blair",
        "Chandigarh" to "",
        "Dadra and Nagar Haveli and Daman and Diu" to "Daman, Diu, Silvassa",
        "Delhi" to "New Delhi, Dwarka, Rohini, Saket, Connaught Place, Okhla",
        "Jammu and Kashmir" to "Srinagar, Jammu, Anantnag, Baramulla, Udhampur",
        "Ladakh" to "Leh, Kargil",
        "Lakshadweep" to "Kavaratti",
        "Puducherry" to "Karaikal, Mahe, Yanam",
    ).mapValues { (_, cities) -> cities.split(", ").filter { it.isNotEmpty() } }

    /** Older or other spellings that job sites still use, word by word. */
    private val spellings = mapOf(
        "Bangalore" to "Bengaluru", "Cochin" to "Kochi", "Trivandrum" to "Thiruvananthapuram", "Calicut" to "Kozhikode", "Trichur" to "Thrissur", "Palghat" to "Palakkad",
        "Cannanore" to "Kannur", "Alleppey" to "Alappuzha", "Quilon" to "Kollam", "Bombay" to "Mumbai", "Poona" to "Pune", "Madras" to "Chennai", "Calcutta" to "Kolkata",
        "Gurgaon" to "Gurugram", "Mysore" to "Mysuru", "Mangalore" to "Mangaluru", "Hubli" to "Hubballi", "Belgaum" to "Belagavi", "Gulbarga" to "Kalaburagi", "Bellary" to "Ballari",
        "Bijapur" to "Vijayapura", "Shimoga" to "Shivamogga", "Tumkur" to "Tumakuru", "Baroda" to "Vadodara", "Vizag" to "Visakhapatnam", "Vishakhapatnam" to "Visakhapatnam",
        "Trichy" to "Tiruchirappalli", "Tuticorin" to "Thoothukudi", "Tirupur" to "Tiruppur", "Pondicherry" to "Puducherry", "Allahabad" to "Prayagraj", "Orissa" to "Odisha",
        "Bhubaneshwar" to "Bhubaneswar", "Uttaranchal" to "Uttarakhand", "Nasik" to "Nashik", "Panjim" to "Panaji", "Gauhati" to "Guwahati", "Simla" to "Shimla", "NCR" to "Delhi",
    ).entries.associate { (old, new) -> TextMatch.words(old).single() to TextMatch.words(new).single() }

    private data class City(val name: String, val state: String, val words: List<String>)

    private val stateWords = states.keys.associateWith { TextMatch.words(it) }
    private val cities = states.flatMap { (state, names) -> names.map { City(it, state, TextMatch.words(it)) } }
    private val cityByFirstWord = cities.groupBy { it.words.first() }

    /** What a job's place text names. */
    private data class Found(val states: Set<String>, val cities: Set<City>, val remote: Boolean)

    /** Jobs share a few hundred place texts, so each is worked out once. */
    private val known = java.util.concurrent.ConcurrentHashMap<String, Found>()

    private fun read(place: String): Found = known.getOrPut(place) {
        val words = TextMatch.words(place).map { spellings[it] ?: it }
        fun at(i: Int, part: List<String>) = i + part.size <= words.size && words.subList(i, i + part.size) == part
        val named = stateWords.filterValues { part -> words.indices.any { at(it, part) } }.keys
        val inCities = words.indices.flatMap { i -> cityByFirstWord[words[i]].orEmpty().filter { at(i, it.words) } }
        // "Bilaspur, Chhattisgarh" is not the Bilaspur in Himachal Pradesh.
        Found(named, inCities.filter { named.isEmpty() || it.state in named }.toSet().ifEmpty { if (named.isEmpty()) inCities.toSet() else emptySet() }, "remote" in words || TextMatch.contains(place, "work from home"))
    }

    fun isRemote(place: String) = read(place).remote

    /** False for a text such as "India", which could be anywhere. */
    fun isClear(place: String) = read(place).let { it.states.isNotEmpty() || it.cities.isNotEmpty() }

    /** Whether [place], as a job gives it, lies in one of [picked]. */
    fun matches(place: String, picked: Set<String>): Boolean {
        val found = read(place)
        return picked.any { pick ->
            val state = pick.substringAfterLast(", ")
            when {
                pick in states -> pick in found.states || found.cities.any { it.state == pick }
                state in states -> found.cities.any { it.state == state && it.name == pick.substringBeforeLast(", ") }
                // Typed by the user in an older version, and not in the list.
                else -> TextMatch.contains(place, pick)
            }
        }
    }

    /** Splits "some company mumbai navi mumbai" into the company's words and its places, which stand at the end. */
    fun splitEnd(all: List<String>): Pair<List<String>, String> {
        val words = all.map { raw -> (TextMatch.words(raw).singleOrNull() ?: raw.lowercase()).let { spellings[it] ?: it } }
        val places = mutableListOf<String>()
        var end = words.size
        // The first word always belongs to the company.
        while (end > 1) {
            fun ends(part: List<String>) = part.size < end && words.subList(end - part.size, end) == part
            val (name, size) = when {
                ends(AT_HOME) -> "Remote" to AT_HOME.size
                else -> cities.filter { ends(it.words) }.maxByOrNull { it.words.size }?.let { it.name to it.words.size }
                    ?: stateWords.entries.firstOrNull { ends(it.value) }?.let { it.key to it.value.size } ?: break
            }
            places.add(0, name)
            end -= size
        }
        return all.take(end) to places.distinct().joinToString()
    }

    private val AT_HOME = listOf("work", "from", "home")

    /** The picks for a place that was typed as free text: the state, the city in every state that has one, or the text itself. */
    fun picksFor(typed: String): Set<String> {
        val found = read(typed)
        val whole = TextMatch.words(typed).map { spellings[it] ?: it }
        states.keys.firstOrNull { stateWords[it] == whole }?.let { return setOf(it) }
        return found.cities.filter { it.words == whole }.map { "${it.name}, ${it.state}" }.toSet().ifEmpty { setOf(typed) }
    }
}
