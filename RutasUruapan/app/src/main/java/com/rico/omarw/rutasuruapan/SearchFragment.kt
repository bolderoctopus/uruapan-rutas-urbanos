package com.rico.omarw.rutasuruapan

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.AutoCompleteTextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.model.RectangularBounds
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.PlacesClient
import com.rico.omarw.rutasuruapan.Constants.COMPLETION_THRESHOLD
import com.rico.omarw.rutasuruapan.Constants.DEBUG_TAG
import com.rico.omarw.rutasuruapan.Constants.PreferenceKeys
import com.rico.omarw.rutasuruapan.Utils.checkInternetConnection
import com.rico.omarw.rutasuruapan.Utils.getLatLng
import com.rico.omarw.rutasuruapan.Utils.hideKeyboard
import com.rico.omarw.rutasuruapan.adapters.AutoCompleteAdapter
import com.rico.omarw.rutasuruapan.databinding.FragmentSearchBinding
import com.rico.omarw.rutasuruapan.models.AutocompleteItemModel
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import kotlin.collections.ArrayList
import kotlin.getValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class SearchFragment : Fragment() {

    private val routeViewModel: RouteViewModel by activityViewModels()

    enum class MarkerType {
        Origin,
        Destination
    }

    // todo: move to viewmodel or controller
    private var originLatLng: LatLng? = null
    private var destinationLatLng: LatLng? = null

    private var _binding: FragmentSearchBinding? = null
    private val binding get() = _binding!!

    private lateinit var autoCompleteAdapter: AutoCompleteAdapter
    private lateinit var geocoder: Geocoder
    private lateinit var placesClient: PlacesClient

    private lateinit var listener: OnFragmentInteractionListener
    private var currentLocationOwner: MarkerType? = null
    private var shouldDisplayRemoveMarkerDialog: Boolean = true

    override fun onAttach(context: Context) {
        super.onAttach(context)
        if (context is OnFragmentInteractionListener) {
            listener = context
        } else {
            throw RuntimeException("$context must implement OnFragmentInteractionListener")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let {
            originLatLng = getLatLng(it, ORIGIN_LATLNG_KEY)
            destinationLatLng = getLatLng(it, DESTINATION_LATLNG_KEY)
            currentLocationOwner = it.getString(CURRENT_LOCATION_OWNER_KEY)?.let(MarkerType::valueOf)
        }
        if (context == null) return
        placesClient = Places.createClient(requireContext())
        shouldDisplayRemoveMarkerDialog =
            InformativeDialogs.shouldDisplayRemoveMarkerDialog(requireContext())
    }

    // The text of the AutoCompleteTextViews is restored by the views themselves, the coordinates they represent need to be saved here
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(ORIGIN_LATLNG_KEY, originLatLng)
        outState.putParcelable(DESTINATION_LATLNG_KEY, destinationLatLng)
        outState.putString(CURRENT_LOCATION_OWNER_KEY, currentLocationOwner?.name)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        _binding = FragmentSearchBinding.inflate(inflater, container, false)

        binding.apply {
            searchButton.setOnClickListener { search() }

            originAutocompleteTextview.tag = MarkerType.Origin
            destinationAutocompleteTextview.tag = MarkerType.Destination

            originAutocompleteTextview.setOnFocusChangeListener { _, hasFocus ->
                try {
                    if (hasFocus) originAutocompleteTextview.showDropDown()
                } catch (error: Exception) {
                    Log.e(DEBUG_TAG, error.message ?: "")
                }
            }

            originAutocompleteTextview.setOnClickListener { originAutocompleteTextview.showDropDown() }
            originAutocompleteTextview.setOnItemClickListener(this@SearchFragment::onAutoCompleteItemClick)
            originAutocompleteTextview.threshold = COMPLETION_THRESHOLD

            destinationAutocompleteTextview.setOnClickListener { destinationAutocompleteTextview.showDropDown() }
            destinationAutocompleteTextview.setOnItemClickListener(this@SearchFragment::onAutoCompleteItemClick)
            destinationAutocompleteTextview.threshold = COMPLETION_THRESHOLD

            if (context != null) {
                val locationClient = LocationServices.getFusedLocationProviderClient(requireContext())
                autoCompleteAdapter = AutoCompleteAdapter(
                    requireContext(),
                    // The adapter belongs to this view; safe to use here because onCreateView returns a non-null view
                    viewLifecycleOwner.lifecycleScope,
                    locationClient,
                    placesClient,
                    uruapanBounds,
                    // Keep "Use Current Location" hidden if it was already selected before the fragment was recreated
                    includeCurrentLocation = currentLocationOwner == null,
                    includePickLocation = true
                )
                destinationAutocompleteTextview.setAdapter(autoCompleteAdapter)
                originAutocompleteTextview.setAdapter(autoCompleteAdapter)
            }

            originTextInput.setEndIconOnClickListener { clearAutoCompleteTextView(MarkerType.Origin) }
            destinationTextInput.setEndIconOnClickListener { clearAutoCompleteTextView(MarkerType.Destination) }
        }

        return binding.root
    }

    fun startUpdatePosition(markerType: MarkerType, latLng: LatLng) {
        ignoreFiltering(true)
        val autocompleteTextview: AutoCompleteTextView
        when (markerType) {
            MarkerType.Origin -> {
                originLatLng = latLng
                binding.originTextInput.error = null
                autocompleteTextview = binding.originAutocompleteTextview
            }

            MarkerType.Destination -> {
                destinationLatLng = latLng
                binding.destinationTextInput.error = null
                autocompleteTextview = binding.destinationAutocompleteTextview
            }
        }
        autocompleteTextview.isEnabled = false
        autocompleteTextview.setText(getString(R.string.lat_lng, latLng.latitude, latLng.longitude))
    }

    fun updatePosition(markerType: MarkerType, latLng: LatLng) {
        when (markerType) {
            MarkerType.Origin -> {
                originLatLng = latLng
                binding.originAutocompleteTextview.setText(
                    getString(
                        R.string.lat_lng,
                        latLng.latitude,
                        latLng.longitude
                    )
                )
            }

            MarkerType.Destination -> {
                destinationLatLng = latLng
                binding.destinationAutocompleteTextview.setText(
                    getString(
                        R.string.lat_lng,
                        latLng.latitude,
                        latLng.longitude
                    )
                )
            }
        }
    }

    fun endUpdatePosition(markerType: MarkerType, latLng: LatLng) {
        binding.apply {
            when (markerType) {
                MarkerType.Origin -> {
                    originLatLng = latLng
                    originAutocompleteTextview.isEnabled = true
                    originAutocompleteTextview.setText(
                        getString(
                            R.string.lat_lng,
                            latLng.latitude,
                            latLng.longitude
                        )
                    )
                    restoreCurrentLocation(MarkerType.Origin)
                }

                MarkerType.Destination -> {
                    destinationLatLng = latLng
                    destinationAutocompleteTextview.isEnabled = true
                    destinationAutocompleteTextview.setText(
                        getString(
                            R.string.lat_lng,
                            latLng.latitude,
                            latLng.longitude
                        )
                    )
                    restoreCurrentLocation(MarkerType.Destination)
                }
            }
        }
        findPlaceByLatLng(markerType, latLng)
    }

    fun oneTimeUpdatePosition(markerType: MarkerType, latLng: LatLng) {
        binding.apply {
            when (markerType) {
                MarkerType.Origin -> {
                    if (originAutocompleteTextview.hasFocus()) originAutocompleteTextview.clearFocus()
                    originLatLng = latLng
                    originTextInput.error = null
                    originAutocompleteTextview.setText(
                        getString(
                            R.string.lat_lng,
                            latLng.latitude,
                            latLng.longitude
                        )
                    )
                }

                MarkerType.Destination -> {
                    if (destinationAutocompleteTextview.hasFocus()) destinationAutocompleteTextview.clearFocus()
                    destinationLatLng = latLng
                    destinationTextInput.error = null
                    destinationAutocompleteTextview.setText(
                        getString(
                            R.string.lat_lng,
                            latLng.latitude,
                            latLng.longitude
                        )
                    )
                }
            }
        }
        findPlaceByLatLng(markerType, latLng)
    }

    private fun onAutoCompleteItemClick(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
        val markerType: MarkerType
        val item = autoCompleteAdapter.getItem(position)
        val title: String

        binding.apply {
            if (originAutocompleteTextview.hasFocus()) {
                title = getString(R.string.marker_title_origin)
                originTextInput.error = null
                markerType = MarkerType.Origin
                if (item.kind != AutocompleteItemModel.ItemKind.PickLocation) {
                    destinationAutocompleteTextview.requestFocus()
                } else {
                    originAutocompleteTextview.clearFocus()
                    hideKeyboard(requireContext(), originAutocompleteTextview.windowToken)
                }
            } else {
                title = getString(R.string.marker_title_destination)
                destinationTextInput.error = null
                markerType = MarkerType.Destination
                hideKeyboard(requireContext(), destinationAutocompleteTextview.windowToken)
            }
        }

        when (item.kind) {
            AutocompleteItemModel.ItemKind.AutocompletePrediction -> { // request coordinates from place id
                val fetchPlaceRequest =
                    FetchPlaceRequest.builder(item.autocompletePrediction!!.placeId, PlaceFields)
                        .setSessionToken(AutocompleteSessionToken.newInstance()).build()
                placesClient.fetchPlace(fetchPlaceRequest).addOnCompleteListener {
                    if (it.isSuccessful && it.result != null) {
                        drawMarker(
                            markerType,
                            it.result?.place?.location,
                            title,
                            true,
                            false
                        )
                    }
                }
            }

            AutocompleteItemModel.ItemKind.PickLocation -> {
                displayRemoveMarkerDialog()
                drawMarker(markerType, null, title, false, true)
            }

            AutocompleteItemModel.ItemKind.CurrentLocation -> {
                drawMarker(markerType, item.currentLatLng, title, true, false)
                currentLocationOwner = markerType
                // Si la opcion de "Use Current Location" es seleccionada en un textView esta ya no se mostrara hasta que se presione el boton de limpiar o cambie de ubicacion el marcador
                // correspondiente al textview
                autoCompleteAdapter.removeCurrentLocation()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun findPlaceByLatLng(markerType: MarkerType, latLng: LatLng) {
        if (!PreferenceManager.getDefaultSharedPreferences(requireContext())
                .getBoolean(PreferenceKeys.RESOLVE_LOCATIONS_TO_ADDRESSES, true) ||
            (context != null && !checkInternetConnection(requireContext()))
        ) {
            return
        }

        if (!::geocoder.isInitialized) geocoder = Geocoder(requireContext(), Locale.getDefault())

        // Tied to the view so the result can't be written to the binding after onDestroyView
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val addresses: List<Address>? = withContext(Dispatchers.IO) {
                    geocoder.getFromLocation(
                        latLng.latitude,
                        latLng.longitude,
                        1
                    )
                }
                if (!addresses.isNullOrEmpty()) {
                    when (markerType) {
                        MarkerType.Origin -> binding.originAutocompleteTextview.setText(
                            AddressUtils.getShortAddress(
                                addresses[0]
                            )
                        )

                        MarkerType.Destination -> binding.destinationAutocompleteTextview.setText(
                            AddressUtils.getShortAddress(addresses[0])
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: java.lang.Exception) {
                Log.e(TAG, "findPlaceByLatLng", exception)
            }
            ignoreFiltering(false)
        }
    }

    private fun clearAutoCompleteTextView(markerType: MarkerType) {
        when (markerType) {
            MarkerType.Origin -> {
                binding.originAutocompleteTextview.setText("")
                listener.clearMarker(MarkerType.Origin)
                originLatLng = null
                restoreCurrentLocation(MarkerType.Origin)
            }

            MarkerType.Destination -> {
                binding.destinationAutocompleteTextview.setText("")
                listener.clearMarker(MarkerType.Destination)
                destinationLatLng = null
                restoreCurrentLocation(MarkerType.Destination)
            }
        }
    }

    /* Si en uno de los textFields se habia seleccionado la opcion "Use Current Location", pero luego
        1. Presiona el boton de limpiar en ese textView
        o
        2. Mueve el marcador correspondiente a otra ubicaion
        entonces la opcion de "User Current Location" vuelve a estar disponible en el adaptador para ambos textViews

     */
    fun restoreCurrentLocation(v: MarkerType?) {
        if (v == null || currentLocationOwner == v) {
            autoCompleteAdapter.addCurrentLocation()
            currentLocationOwner = null
        }
    }

    private fun search() {
        val currentOrigin = originLatLng
        val currentDestination = destinationLatLng

        if (currentOrigin == null) {
            binding.originTextInput.error = getString(R.string.empty_textview_error)
        } else if (currentDestination == null) {
            binding.destinationTextInput.error = getString(R.string.empty_textview_error)
        } else {
            listener.onSearch(currentOrigin, currentDestination)
        }
    }

    private fun drawMarker(markerType: MarkerType, latLng: LatLng?, title: String, animate: Boolean, bounce: Boolean) {
        if (markerType == MarkerType.Origin) {
            originLatLng = latLng
        } else {
            destinationLatLng = latLng
        }
        listener.drawMarker(latLng, title, markerType, animate, bounce)
    }

    private fun ignoreFiltering(ignore: Boolean) {
        autoCompleteAdapter.ignoreFiltering = ignore
    }

    fun clearInputs() {
        if (currentLocationOwner != null) {
            autoCompleteAdapter.addCurrentLocation()
            currentLocationOwner = null
        }

        originLatLng = null
        destinationLatLng = null

        binding.apply {
            originTextInput.error = null
            originAutocompleteTextview.setText("")

            destinationTextInput.error = null
            destinationAutocompleteTextview.setText("")
        }
    }

    private fun displayRemoveMarkerDialog() {
        if (shouldDisplayRemoveMarkerDialog) {
            shouldDisplayRemoveMarkerDialog = false
            InformativeDialogs.displayHowToRemoveMarkersDialog(
                requireContext(),
                listener.getMapVerticalOffset()
            ) {
                if (context != null) {
                    InformativeDialogs.removeMarkerDialogDisplayed(requireContext())
                }
            }
        }
    }

    interface OnFragmentInteractionListener {
        fun onSearch(origin: LatLng, destination: LatLng)
        fun drawMarker(position: LatLng?, title: String, markerType: MarkerType, animate: Boolean, bounce: Boolean)

        fun clearMarker(markerType: MarkerType)
        fun getMapVerticalOffset(): Int
    }

    companion object {
        const val TAG = "SearchFragment"
        private const val ORIGIN_LATLNG_KEY = "originlatlng"
        private const val DESTINATION_LATLNG_KEY = "destinationlatlng"
        private const val CURRENT_LOCATION_OWNER_KEY = "currentlocationowner"
        val uruapanBounds = RectangularBounds.newInstance(
            LatLng(19.367936, -102.098275),
            LatLng(19.478144, -101.993454)
        )
        val uruapanLatLngBounds = LatLngBounds(
            uruapanBounds.southwest,
            uruapanBounds.northeast
        )

        @JvmStatic
        fun newInstance() = SearchFragment().apply {
        }

        val PlaceFields = ArrayList<Place.Field>().apply {
            add(Place.Field.FORMATTED_ADDRESS)
            add(Place.Field.LOCATION)
        }
    }
}
